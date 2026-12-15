package cn.jualn.miniapp.module.learningtask.web.publication;

import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.web.TaskRequestJson;
import cn.jualn.miniapp.module.learningtask.web.audience.AudienceSelectionJson;
import cn.jualn.miniapp.module.learningtask.web.audience.AudienceSelectionRequest;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

@JsonDeserialize(using = PreviewAudienceRequest.Deserializer.class)
public record PreviewAudienceRequest(PublicationPurpose purpose, AudienceSelectionRequest audience,
                      java.time.OffsetDateTime newAssignmentDeadline, Boolean restoreUnstartedRevoked) {
    public static class Deserializer extends JsonDeserializer<PreviewAudienceRequest> {
        public PreviewAudienceRequest deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode root = parser.getCodec().readTree(parser);
            TaskRequestJson.closed(root, Set.of("purpose", "audience", "newAssignmentDeadline", "restoreUnstartedRevoked"));
            if (!root.path("purpose").isTextual()) {
                throw invalid("purpose");
            }
            PublicationPurpose purpose;
            try {
                purpose = PublicationPurpose.valueOf(root.get("purpose").textValue());
            } catch (IllegalArgumentException failure) {
                throw invalid("purpose");
            }
            return new PreviewAudienceRequest(purpose, AudienceSelectionJson.audience(root.get("audience")), PublicationRequestJson.assignmentDeadline(root), PublicationRequestJson.restore(root));
        }
    }
}
