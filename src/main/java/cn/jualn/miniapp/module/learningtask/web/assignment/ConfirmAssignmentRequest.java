package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftJson;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

@JsonDeserialize(using = ConfirmAssignmentRequest.Deserializer.class)
public record ConfirmAssignmentRequest(boolean confirmed) {
    public static class Deserializer extends JsonDeserializer<ConfirmAssignmentRequest> {
        public ConfirmAssignmentRequest deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode root = parser.getCodec().readTree(parser);
            LearningTaskDraftJson.closed(root, Set.of("confirmed"));
            if (!root.path("confirmed").isBoolean() || !root.get("confirmed").booleanValue()) {
                throw invalid("confirmed");
            }
            return new ConfirmAssignmentRequest(true);
        }
    }
}
