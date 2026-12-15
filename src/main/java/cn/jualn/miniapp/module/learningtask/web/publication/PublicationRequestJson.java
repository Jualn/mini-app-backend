package cn.jualn.miniapp.module.learningtask.web.publication;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.web.TaskRequestJson.time;

public final class PublicationRequestJson {
    private PublicationRequestJson() {}

    public static OffsetDateTime assignmentDeadline(JsonNode root) {
        return root.has("newAssignmentDeadline") ? time(root.get("newAssignmentDeadline")) : null;
    }

    public static Boolean restore(JsonNode root) {
        if (!root.has("restoreUnstartedRevoked")) return null;
        if (!root.get("restoreUnstartedRevoked").isBoolean()) throw invalid("restoreUnstartedRevoked");
        return root.get("restoreUnstartedRevoked").booleanValue();
    }
}
