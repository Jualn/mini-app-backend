package cn.jualn.miniapp.module.documentimport.service.suggestion;

import cn.jualn.miniapp.module.documentimport.model.DocumentImportTarget;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Review the whole response before publishing any fields. Only a frozen timeline can request new evidence. */
@Component
public final class DraftSuggestionReview {
    private final DocumentImportSuggestionValidator validator;
    private final DocumentImportTimelineRecovery timeline;
    private final DocumentImportSectionsRecovery sections;
    private final DocumentImportSectionsCompletion completion;
    private final DocumentImportContentCoverage coverage = new DocumentImportContentCoverage();

    public DraftSuggestionReview(@Qualifier("objectMapper") ObjectMapper mapper,
                                 DocumentImportSuggestionValidator validator) {
        this.validator = validator;
        this.timeline = new DocumentImportTimelineRecovery(mapper, validator);
        this.sections = new DocumentImportSectionsRecovery(mapper, validator);
        this.completion = new DocumentImportSectionsCompletion(mapper, validator);
    }

    /** Empty means cancelled, not a successful review with zero suggestions. */
    public Optional<DraftSuggestions> review(String raw, DocumentImportTarget target, String source, String importId,
                                             Function<JsonNode, String> repairEvidence,
                                             BooleanSupplier hasRepairBudget, BooleanSupplier stopped,
                                             Map<String, Object> sample) {
        var rejected = new ArrayList<DocumentImportSuggestionValidator.Rejection>();
        var evidenceMatches = new ArrayList<DocumentImportSuggestionValidator.EvidenceMatch>();
        var timeEvidence = new ArrayList<DocumentImportTimelineEvidence.TimeEvidence>();
        if (sample != null) {
            sample.put("rejected", rejected);
            sample.put("evidenceMatches", evidenceMatches);
        }
        var initial = validator.validate(raw, target, source, importId,
                rejection -> { if (sample != null) rejected.add(rejection); },
                match -> { if (sample != null) evidenceMatches.add(match); },
                evidence -> { if (sample != null) timeEvidence.add(evidence); });

        // Sample the remaining budget once, after initial validation. Cancellation stays live.
        boolean budgetAvailable = hasRepairBudget.getAsBoolean();
        var recoveredTimeline = timeline.recover(raw, target, source, importId, initial,
                repairEvidence, () -> stopped.getAsBoolean() || !budgetAvailable);
        if (stopped.getAsBoolean()) return Optional.empty();

        String recoveredRaw = recoveredTimeline.raw();
        var recoveredSections = sections.recover(recoveredRaw, target, source, importId, recoveredTimeline.result());
        var completed = completion.complete(recoveredRaw, target, source, importId,
                recoveredSections.result(), recoveredSections.mode());
        var assessment = coverage.inspect(source, completed.result(), recoveredSections.mode());
        var result = coverage.warn(completed.result(), assessment);
        if (sample != null) {
            sample.put("initialValidation", initial);
            sample.put("sectionsRecovery", recoveredSections.mode());
            sample.put("sectionsCompletion", completed.mode());
            sample.put("sectionsAppendedBlocks", completed.appendedBlocks());
            sample.put("timelineRecovery", recoveredTimeline.mode());
            sample.put("timelineRecoveryMillis", recoveredTimeline.elapsedMillis());
            sample.put("recoveryModelCalls", recoveredTimeline.modelCalls());
            if (result.suggestions().stream().anyMatch(c -> "/timeline".equals(c.target()))
                    && !"UNCHANGED".equals(recoveredTimeline.mode())) {
                var recoveredTimes = new ArrayList<DocumentImportTimelineEvidence.TimeEvidence>();
                validator.validate(recoveredRaw, target, source, importId,
                        ignored -> { }, ignored -> { }, recoveredTimes::add);
                sample.put("recoveredTimeEvidence", recoveredTimes);
            }
            sample.put("timeEvidence", timeEvidence);
            sample.put("contentCoverage", assessment);
            sample.put("validation", result);
            sample.put("rejected", rejected);
            sample.put("outcome", "validated");
        }
        return Optional.of(result);
    }
}
