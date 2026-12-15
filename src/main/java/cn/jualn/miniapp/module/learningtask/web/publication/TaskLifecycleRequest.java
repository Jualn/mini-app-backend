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

@JsonDeserialize(using = TaskLifecycleRequest.Deserializer.class)
public record TaskLifecycleRequest(java.time.OffsetDateTime firstDeadline, String reason) {
    public static class Deserializer extends JsonDeserializer<TaskLifecycleRequest> {
        public TaskLifecycleRequest deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode root = parser.getCodec().readTree(parser);
            LearningTaskDraftJson.closed(root, Set.of("firstDeadline", "reason"));
            if (!root.path("reason").isTextual()) {
                throw invalid("reason");
            }
            String reason = root.get("reason").textValue();
            if (reason.codePointCount(0, reason.length()) > 1000 || reason.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0xFEFF)) {
                throw invalid("reason");
            }
            return new TaskLifecycleRequest(root.has("firstDeadline") ? LearningTaskDraftJson.time(root.get("firstDeadline")) : null, reason);
        }
    }
}
