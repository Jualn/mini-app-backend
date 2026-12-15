package cn.jualn.miniapp.module.learningtask.web.publication;

import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftJson;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

@JsonDeserialize(using = ApplyPreviewRequest.Deserializer.class)
public record ApplyPreviewRequest(String previewId, String reason,
                    java.time.OffsetDateTime newAssignmentDeadline, Boolean restoreUnstartedRevoked) {
    public static class Deserializer extends JsonDeserializer<ApplyPreviewRequest> {
        public ApplyPreviewRequest deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode root = parser.getCodec().readTree(parser);
            LearningTaskDraftJson.closed(root, Set.of("previewId", "reason", "newAssignmentDeadline", "restoreUnstartedRevoked"));
            if (!root.path("previewId").isTextual() || root.path("previewId").textValue().isBlank()
                    || root.path("previewId").textValue().length() > 128) {
                throw invalid("previewId");
            }
            String reason = null;
            if (root.has("reason")) {
                if (!root.get("reason").isTextual()) {
                    throw invalid("reason");
                }
                reason = root.get("reason").textValue();
                if (reason.isBlank() || reason.codePointCount(0, reason.length()) > 1000) {
                    throw invalid("reason");
                }
            }
            return new ApplyPreviewRequest(root.get("previewId").textValue(), reason, LearningTaskDraftJson.assignmentDeadline(root), LearningTaskDraftJson.restore(root));
        }
    }
}
