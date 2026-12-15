package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

public final class AssignmentManagementRequest {
    private AssignmentManagementRequest() {}

    @JsonDeserialize(using = WindowReader.class)
    public record Window(String kind, OffsetDateTime endsAt, Boolean creditEligible, String reason) {}

    @JsonDeserialize(using = CorrectionReader.class)
    public record Correction(long submissionId, String decision, String reason) {}

    public static class WindowReader extends JsonDeserializer<Window> {
        @Override public Window getNullValue(DeserializationContext context) {
            throw invalid("kind");
        }

        @Override public Window deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode body = parser.getCodec().readTree(parser);
            String kind = body.path("kind").asText();
            boolean first = "FIRST_SUBMISSION".equals(kind);
            if (!first && !"REVIEW_DELAY_SUPPLEMENT".equals(kind)) throw invalid("kind");
            var fields = first ? Set.of("kind", "endsAt", "reason", "creditEligible") : Set.of("kind", "endsAt", "reason");
            body.fieldNames().forEachRemaining(field -> { if (!fields.contains(field)) throw invalid(field); });
            if (!body.path("endsAt").isTextual()) throw invalid("endsAt");
            var reason = reason(body);
            if (first && !body.path("creditEligible").isBoolean()) throw invalid("creditEligible");
            try {
                return new Window(kind, OffsetDateTime.parse(body.path("endsAt").textValue()),
                        first ? body.path("creditEligible").booleanValue() : null, reason);
            } catch (DateTimeParseException failure) {
                throw invalid("endsAt");
            }
        }
    }

    public static class CorrectionReader extends JsonDeserializer<Correction> {
        @Override public Correction getNullValue(DeserializationContext context) {
            throw invalid("decision");
        }

        @Override public Correction deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode body = parser.getCodec().readTree(parser);
            var fields = Set.of("submissionId", "decision", "reason");
            body.fieldNames().forEachRemaining(field -> { if (!fields.contains(field)) throw invalid(field); });
            var decision = body.path("decision").asText();
            if (!Set.of("APPROVE", "REJECT", "REOPEN").contains(decision)) throw invalid("decision");
            if (!body.path("submissionId").isTextual()) throw invalid("submissionId");
            return new Correction(TaskHttpValues.taskId(body.path("submissionId").asText()), decision, reason(body));
        }
    }

    private static String reason(JsonNode body) {
        var reason = body.path("reason").textValue();
        if (reason == null || reason.isBlank() || reason.codePointCount(0, reason.length()) > 2000)
            throw invalid("reason");
        return reason;
    }
}
