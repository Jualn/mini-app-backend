package cn.jualn.miniapp.module.documentimport.service.suggestion;

import cn.jualn.miniapp.module.documentimport.service.suggestion.DraftFieldValues.CandidateException;
import cn.jualn.miniapp.module.documentimport.service.suggestion.DraftSuggestions.Candidate;
import cn.jualn.miniapp.module.documentimport.service.suggestion.DraftSuggestions.Warning;
import cn.jualn.miniapp.module.documentimport.model.DocumentImportTarget;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static cn.jualn.miniapp.module.documentimport.service.suggestion.DraftFieldValues.invalid;
import static cn.jualn.miniapp.module.documentimport.service.suggestion.DraftFieldValues.only;
import static cn.jualn.miniapp.module.documentimport.service.suggestion.DraftFieldValues.textual;

/** Turns untrusted model JSON into complete, canonical Draft-property candidates. */
@Component
public class DocumentImportSuggestionValidator {
    private static final Set<String> ACTIVITY = Set.of("title", "summary", "category", "organizer", "audienceScope",
            "audienceSummary", "primaryLocation", "registrationMode", "participantMode", "capacity", "capacityUnit",
            "registrationForm", "timeline", "sections", "actions", "contacts");
    private static final Set<String> PUBLIC_EVENT = Set.of("title", "summary", "type", "sourceName", "sourceUrl",
            "officialUrl", "timeline", "sections", "actions", "contacts");
    private final ObjectMapper mapper;
    private final DraftFieldValues fields;

    public DocumentImportSuggestionValidator(@Qualifier("objectMapper") ObjectMapper mapper) {
        this.mapper = mapper;
        this.fields = new DraftFieldValues(mapper);
    }

    public DraftSuggestions validate(String raw, DocumentImportTarget target, String sourceText, String importId) {
        return validate(raw, target, sourceText, importId, rejection -> { });
    }

    DraftSuggestions validate(String raw, DocumentImportTarget target, String sourceText, String importId,
                              Consumer<Rejection> onRejected) {
        return validate(raw, target, sourceText, importId, onRejected, match -> { });
    }

    DraftSuggestions validate(String raw, DocumentImportTarget target, String sourceText, String importId,
                              Consumer<Rejection> onRejected, Consumer<EvidenceMatch> onEvidenceMatch) {
        return validate(raw, target, sourceText, importId, onRejected, onEvidenceMatch, evidence -> { });
    }

    DraftSuggestions validate(String raw, DocumentImportTarget target, String sourceText, String importId,
                              Consumer<Rejection> onRejected, Consumer<EvidenceMatch> onEvidenceMatch,
                              Consumer<DocumentImportTimelineEvidence.TimeEvidence> onTimeEvidence) {
        JsonNode root;
        try {
            root = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readTree(raw);
        } catch (Exception exception) {
            throw new InvalidModelOutputException("模型输出无法解析为 JSON");
        }
        if (root == null || !root.isObject() || !only(root, Set.of("suggestions")) || !root.path("suggestions").isArray()) {
            throw new InvalidModelOutputException("模型输出必须是仅包含 suggestions 数组的对象");
        }

        List<Candidate> accepted = new ArrayList<>();
        List<Warning> warnings = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        DocumentImportEvidenceMatcher evidenceMatcher = new DocumentImportEvidenceMatcher(sourceText);
        var timelineEvidence = new DocumentImportTimelineEvidence(sourceText);
        int ordinal = 0;
        for (JsonNode item : root.path("suggestions")) {
            ordinal++;
            String targetPointer = item.path("target").isTextual() ? item.path("target").asText() : null;
            String stage = "candidate-structure";
            try {
                if (!item.isObject() || !only(item, Set.of("target", "value", "excerpts"))
                        || targetPointer == null
                        || !item.has("value") || !item.path("excerpts").isArray()) {
                    throw invalid("候选结构不完整");
                }
                stage = "target";
                if (validPointer(targetPointer) == null) throw invalid("非法 target：必须为以 / 开头的顶层 JSON Pointer");
                String field = targetPointer.substring(1);
                if (!(target == DocumentImportTarget.ACTIVITY ? ACTIVITY : PUBLIC_EVENT).contains(field)) throw invalid("目标字段不允许");
                if (!seen.add(field)) throw invalid("相同 target 重复");
                stage = "source-evidence";
                List<String> excerpts = excerpts(item.path("excerpts"), evidenceMatcher, targetPointer, onEvidenceMatch);
                stage = item.path("value").isArray() ? "array-schema" : "field-schema";
                JsonNode value = fields.canonicalValue(field, item.path("value"), target, importId, ordinal);
                if ("timeline".equals(field)) {
                    stage = "source-semantics";
                    try {
                        timelineEvidence.validate((ArrayNode) value, excerpts, onTimeEvidence,
                                message -> warnings.add(new Warning("AMBIGUOUS_SOURCE", "/timeline", message)));
                    } catch (IllegalArgumentException exception) {
                        throw invalid(exception.getMessage());
                    }
                }
                accepted.add(new Candidate(targetPointer, value, excerpts));
            } catch (CandidateException exception) {
                onRejected.accept(new Rejection(targetPointer, stage, exception.getMessage()));
                warnings.add(new Warning("INVALID_SUGGESTION", validPointer(targetPointer),
                        "已省略不符合当前 Draft 约束的候选。"));
            }
        }
        crossValidate(accepted, warnings, onRejected);
        return new DraftSuggestions(List.copyOf(accepted), List.copyOf(warnings));
    }

    private void crossValidate(List<Candidate> candidates, List<Warning> warnings, Consumer<Rejection> onRejected) {
        Map<String, Candidate> byTarget = new LinkedHashMap<>();
        candidates.forEach(value -> byTarget.put(value.target(), value));
        boolean capacity = byTarget.containsKey("/capacity");
        boolean unit = byTarget.containsKey("/capacityUnit");
        if (capacity != unit) remove(byTarget, candidates, warnings, Set.of("/capacity", "/capacityUnit"), onRejected, "名额与单位缺少配对候选");

        String registration = textValue(byTarget.get("/registrationMode"));
        String participant = textValue(byTarget.get("/participantMode"));
        String capacityUnit = textValue(byTarget.get("/capacityUnit"));
        boolean mini = "MINI_PROGRAM".equals(registration) || "MINI_PROGRAM_AND_EXTERNAL".equals(registration);
        if (registration != null && byTarget.containsKey("/registrationForm") && !mini) {
            remove(byTarget, candidates, warnings, Set.of("/registrationForm"), onRejected, "当前报名方式不使用平台报名表");
        }
        if (mini && participant != null && !"INDIVIDUAL".equals(participant)) {
            remove(byTarget, candidates, warnings, Set.of("/participantMode"), onRejected, "平台报名仅支持个人参加");
        }
        if (mini && capacityUnit != null && !"PERSON".equals(capacityUnit)) {
            remove(byTarget, candidates, warnings, Set.of("/capacity", "/capacityUnit"), onRejected, "平台报名名额单位必须为人");
        }
        if (participant != null && capacityUnit != null
                && (("INDIVIDUAL".equals(participant) && !"PERSON".equals(capacityUnit))
                || ("TEAM".equals(participant) && !"TEAM".equals(capacityUnit)))) {
            remove(byTarget, candidates, warnings, Set.of("/capacity", "/capacityUnit"), onRejected, "参加方式与名额单位不匹配");
        }
    }

    private void remove(Map<String, Candidate> byTarget, List<Candidate> candidates, List<Warning> warnings,
                        Set<String> targets, Consumer<Rejection> onRejected, String reason) {
        candidates.stream().filter(candidate -> targets.contains(candidate.target()))
                .forEach(candidate -> onRejected.accept(new Rejection(candidate.target(), "cross-field", reason)));
        boolean removed = candidates.removeIf(candidate -> targets.contains(candidate.target()));
        targets.forEach(byTarget::remove);
        if (removed) warnings.add(new Warning("INCOMPLETE_CONFIGURATION", null,
                "已省略缺少配对依据或跨字段不一致的配置建议。"));
    }

    private List<String> excerpts(JsonNode value, DocumentImportEvidenceMatcher matcher, String target,
                                  Consumer<EvidenceMatch> onEvidenceMatch) {
        if (value.isEmpty() || value.size() > 100) throw invalid("来源依据缺失");
        List<String> result = new ArrayList<>();
        for (JsonNode excerpt : value) {
            String text = textual(excerpt, 4000);
            var match = matcher.match(text);
            if (match == null) throw invalid("引用[" + result.size() + "]不在提取文本中（精确及受限排版空白匹配均失败）");
            onEvidenceMatch.accept(new EvidenceMatch(target, result.size(), match.mode(), match.start(), match.end()));
            result.add(match.original());
        }
        return List.copyOf(result);
    }

    private String validPointer(String value) {
        return value != null && value.matches("^/[^/]+$") ? value : null;
    }

    private String textValue(Candidate candidate) {
        return candidate == null || !candidate.value().isTextual() ? null : candidate.value().asText();
    }

    record Rejection(String target, String stage, String reason) { }
    record EvidenceMatch(String target, int excerptIndex, String mode, int sourceStart, int sourceEnd) { }

    public static final class InvalidModelOutputException extends RuntimeException {
        public InvalidModelOutputException(String message) { super(message); }
    }
}
