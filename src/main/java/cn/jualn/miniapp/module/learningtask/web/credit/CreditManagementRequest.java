package cn.jualn.miniapp.module.learningtask.web.credit;

import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import cn.jualn.miniapp.module.learningtask.web.TaskRequestJson;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

public final class CreditManagementRequest {
    private CreditManagementRequest() {}

    @JsonDeserialize(using = PreviewReader.class)
    public record Preview(CreditSelection credit, String reason) {}

    @JsonDeserialize(using = ApplyReader.class)
    public record Apply(String previewId) {}

    @JsonDeserialize(using = BackfillReader.class)
    public record Backfill(List<Long> assignmentIds, CreditSelection credit, String reason) {}

    public static class PreviewReader extends JsonDeserializer<Preview> {
        @Override public Preview getNullValue(DeserializationContext context) {
            throw invalid("body");
        }

        @Override public Preview deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode body = parser.getCodec().readTree(parser);
            TaskRequestJson.closed(body, Set.of("credit", "reason"));
            if (!body.has("credit")) throw invalid("credit");
            return new Preview(body.hasNonNull("credit") ? CreditSelectionJson.credit(body.get("credit")) : null, reason(body));
        }
    }

    public static class ApplyReader extends JsonDeserializer<Apply> {
        @Override public Apply getNullValue(DeserializationContext context) {
            throw invalid("body");
        }

        @Override public Apply deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode body = parser.getCodec().readTree(parser);
            TaskRequestJson.closed(body, Set.of("previewId"));
            var preview = body.path("previewId").textValue();
            if (preview == null || preview.isBlank() || preview.length() > 128) throw invalid("previewId");
            return new Apply(preview);
        }
    }

    public static class BackfillReader extends JsonDeserializer<Backfill> {
        @Override public Backfill getNullValue(DeserializationContext context) {
            throw invalid("body");
        }

        @Override public Backfill deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode body = parser.getCodec().readTree(parser);
            TaskRequestJson.closed(body, Set.of("assignmentIds", "credit", "reason"));
            var input = body.path("assignmentIds");
            if (!input.isArray() || input.isEmpty() || input.size() > 500) throw invalid("assignmentIds");
            var assignmentIds = new LinkedHashSet<Long>();
            for (var value : input) {
                if (!value.isTextual() || !assignmentIds.add(TaskHttpValues.taskId(value.textValue()))) throw invalid("assignmentIds");
            }
            return new Backfill(List.copyOf(assignmentIds), CreditSelectionJson.credit(body.path("credit")), reason(body));
        }
    }

    private static String reason(JsonNode body) {
        var reason = body.path("reason").textValue();
        if (reason == null || reason.isBlank() || reason.codePointCount(0, reason.length()) > 2000) throw invalid("reason");
        return reason;
    }
}
