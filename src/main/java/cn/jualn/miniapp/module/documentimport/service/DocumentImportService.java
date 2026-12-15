package cn.jualn.miniapp.module.documentimport.service;

import cn.jualn.miniapp.module.documentimport.DocumentImportProperties;
import cn.jualn.miniapp.module.documentimport.model.DocumentImportTarget;
import cn.jualn.miniapp.module.documentimport.service.DocumentImportSuggestionValidator.Candidate;
import cn.jualn.miniapp.module.documentimport.service.DocumentImportSuggestionValidator.InvalidModelOutputException;
import cn.jualn.miniapp.module.documentimport.service.DocumentImportSuggestionValidator.ValidationResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientException;

import java.util.Map;
import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Supplier;

@Slf4j
@Service
public class DocumentImportService {
    private final DocumentImportAuthorizer authorizer;
    private final DocumentImportPromptBuilder promptBuilder;
    private final DocumentImportAiGateway aiGateway;
    private final DocumentImportSuggestionValidator suggestionValidator;
    private final ObjectMapper objectMapper;
    private final long streamTimeoutMillis;
    private final long minimumRepairBudgetMillis;
    private final DocumentImportDiagnostics diagnostics;

    public DocumentImportService(DocumentImportPromptBuilder promptBuilder,
                                 DocumentImportAiGateway aiGateway,
                                 DocumentImportSuggestionValidator suggestionValidator,
                                 @Qualifier("objectMapper") ObjectMapper objectMapper,
                                 DocumentImportProperties properties, DocumentImportAuthorizer authorizer) {
        this.authorizer = authorizer;
        this.promptBuilder = promptBuilder;
        this.aiGateway = aiGateway;
        this.suggestionValidator = suggestionValidator;
        this.objectMapper = objectMapper;
        this.streamTimeoutMillis = properties.getStreamTimeout().toMillis();
        this.minimumRepairBudgetMillis = properties.getAiReadIdleTimeout().toMillis() + 5000;
        this.diagnostics = new DocumentImportDiagnostics(objectMapper, properties);
    }

    public record ParsedDocument(String text, String extractionScope) {}

    public interface Progress {
        long startedNanos();
        boolean stopped();
        void started(String extractionScope);
        void suggestion(Candidate candidate);
        void warning(String code, String target, String message);
        void completed();
        void failed(String code, String stage, boolean retryable, String message);
    }

    /** Keep extraction synchronous: neither the multipart body nor the login context crosses threads. */
    public Attempt prepare(DocumentImportTarget target, String filename, Supplier<ParsedDocument> extract) {
        long actor = authorizer.requireEdit(target);
        String importId = UUID.randomUUID().toString();
        Map<String, Object> sample = diagnostics.begin(importId, filename, target);
        try {
            return new Attempt(actor, importId, target, extract.get(), sample);
        } catch (RuntimeException exception) {
            if (sample != null) {
                sample.put("outcome", "extraction-failed");
                sample.put("exceptionType", exception.getClass().getSimpleName());
                diagnostics.write(sample);
            }
            throw exception;
        }
    }

    /** The connection owns cancellation. An attempt can suggest drafts, never write them. */
    public final class Attempt {
        private final long actor;
        private final String importId;
        private final DocumentImportTarget target;
        private final ParsedDocument document;
        private final Map<String, Object> sample;

        private Attempt(long actor, String importId, DocumentImportTarget target, ParsedDocument document,
                        Map<String, Object> sample) {
            this.actor = actor;
            this.importId = importId;
            this.target = target;
            this.document = document;
            this.sample = sample;
        }

        public String importId() { return importId; }
        public DocumentImportTarget target() { return target; }
        public void requireEdit() { authorizer.requireEdit(actor, target); }
        public void generate(Progress progress) { run(this, progress); }
    }

    private void run(Attempt attempt, Progress session) {
        ParsedDocument document = attempt.document;
        Map<String, Object> sample = attempt.sample;
        try {
            String prompt = promptBuilder.build(attempt.target, document.extractionScope(), document.text());
            if (sample != null) {
                sample.put("extractionScope", document.extractionScope());
                sample.put("extractedText", document.text());
                sample.put("prompt", prompt);
                sample.put("model", aiGateway.modelName());
            }
            session.started(document.extractionScope());
            session.warning("EXTRACTION_SCOPE_LIMITED", null,
                    "仅处理正文可提取文字，图片和其他结构中的信息需人工核对。");
            if (session.stopped()) return;

            String raw = aiGateway.generate(prompt);
            if (sample != null) sample.put("rawModelOutput", raw);
            if (session.stopped()) return;
            var rejected = new ArrayList<DocumentImportSuggestionValidator.Rejection>();
            var evidenceMatches = new ArrayList<DocumentImportSuggestionValidator.EvidenceMatch>();
            var timeEvidence = new ArrayList<DocumentImportTimelineEvidence.TimeEvidence>();
            if (sample != null) sample.put("rejected", rejected);
            if (sample != null) sample.put("evidenceMatches", evidenceMatches);
            ValidationResult result = suggestionValidator.validate(raw, attempt.target, document.text(), attempt.importId,
                    rejection -> { if (sample != null) rejected.add(rejection); },
                    match -> { if (sample != null) evidenceMatches.add(match); },
                    evidence -> { if (sample != null) timeEvidence.add(evidence); });
            ValidationResult initial = result;
            boolean repairBudgetAvailable = streamTimeoutMillis
                    - (System.nanoTime() - session.startedNanos()) / 1_000_000 >= minimumRepairBudgetMillis;
            var timelineRecovery = new DocumentImportTimelineRecovery(objectMapper, suggestionValidator)
                    .recover(raw, attempt.target, document.text(), attempt.importId, initial,
                            frozen -> aiGateway.generate(promptBuilder.buildTimelineEvidenceRepair(
                                    attempt.target, document.extractionScope(), document.text(), frozen)),
                            () -> session.stopped() || !repairBudgetAvailable);
            if (session.stopped()) return;
            String recoveredRaw = timelineRecovery.raw();
            result = timelineRecovery.result();
            var recovery = new DocumentImportSectionsRecovery(objectMapper, suggestionValidator)
                    .recover(recoveredRaw, attempt.target, document.text(), attempt.importId, result);
            result = recovery.result();
            var completion = new DocumentImportSectionsCompletion(objectMapper, suggestionValidator)
                    .complete(recoveredRaw, attempt.target, document.text(), attempt.importId, result, recovery.mode());
            result = completion.result();
            var coverageChecker = new DocumentImportContentCoverage();
            var coverage = coverageChecker.inspect(document.text(), result, recovery.mode());
            result = coverageChecker.warn(result, coverage);
            if (sample != null) {
                sample.put("initialValidation", initial);
                sample.put("sectionsRecovery", recovery.mode());
                sample.put("sectionsCompletion", completion.mode());
                sample.put("sectionsAppendedBlocks", completion.appendedBlocks());
                sample.put("timelineRecovery", timelineRecovery.mode());
                sample.put("timelineRecoveryMillis", timelineRecovery.elapsedMillis());
                sample.put("recoveryModelCalls", timelineRecovery.modelCalls());
                if (result.suggestions().stream().anyMatch(c -> "/timeline".equals(c.target()))
                        && !"UNCHANGED".equals(timelineRecovery.mode())) {
                    var recoveredTimes = new ArrayList<DocumentImportTimelineEvidence.TimeEvidence>();
                    suggestionValidator.validate(recoveredRaw, attempt.target, document.text(), attempt.importId,
                            ignored -> { }, ignored -> { }, recoveredTimes::add);
                    sample.put("recoveredTimeEvidence", recoveredTimes);
                }
                sample.put("timeEvidence", timeEvidence);
                sample.put("contentCoverage", coverage);
                sample.put("validation", result);
                sample.put("rejected", rejected);
                sample.put("outcome", "validated");
            }
            for (Candidate candidate : result.suggestions()) {
                if (session.stopped()) return;
                session.suggestion(candidate);
            }
            for (var warning : result.warnings()) {
                if (session.stopped()) return;
                session.warning(warning.code(), warning.target(), warning.message());
            }
            session.completed();
        } catch (InvalidModelOutputException exception) {
            if (sample != null) {
                sample.put("outcome", "invalid-model-output");
                sample.put("validationError", exception.getMessage());
            }
            session.failed("AI_OUTPUT_INVALID", "GENERATION", true,
                    "建议结果无法安全解析，可重新上传开始新尝试。");
        } catch (DataBufferLimitException exception) {
            if (sample != null) sample.put("outcome", "processing-limit-exceeded");
            session.failed("PROCESSING_LIMIT_EXCEEDED", "GENERATION", false,
                    "处理规模超出当前服务能力，请改用更小的文档。");
        } catch (WebClientException exception) {
            if (sample != null) sample.put("outcome", "ai-unavailable");
            session.failed("AI_UNAVAILABLE", "GENERATION", true,
                    "建议服务暂时不可用，可重新上传开始新尝试。");
        } catch (RuntimeException exception) {
            if (sample != null) {
                sample.put("outcome", "generation-failed");
                sample.put("exceptionType", exception.getClass().getSimpleName());
            }
            if (!session.stopped()) {
                log.error("Document import failed importId={}", attempt.importId, exception);
                session.failed("INTERNAL_ERROR", "GENERATION", false,
                        "建议处理失败，请稍后重新上传。");
            }
        } finally {
            diagnostics.write(sample);
        }
    }
}
