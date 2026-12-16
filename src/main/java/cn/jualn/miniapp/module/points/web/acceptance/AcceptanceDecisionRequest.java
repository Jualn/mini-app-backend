package cn.jualn.miniapp.module.points.web.acceptance;

import cn.jualn.miniapp.module.points.service.acceptance.PointAcceptanceSettingsService.Decision;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static cn.jualn.miniapp.module.points.model.PointsProblems.invalid;

public record AcceptanceDecisionRequest(Boolean enabled, String reason) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static AcceptanceDecisionRequest parse(JsonNode root) {
        if (root == null || !root.isObject()) throw invalid("body");
        root.fieldNames().forEachRemaining(field -> {
            if (!"enabled".equals(field) && !"reason".equals(field)) throw invalid(field);
        });
        if (!root.has("enabled") || !root.get("enabled").isBoolean()) throw invalid("enabled");
        if (!root.has("reason") || !root.get("reason").isTextual()) throw invalid("reason");
        return new AcceptanceDecisionRequest(root.get("enabled").booleanValue(), root.get("reason").textValue());
    }

    Decision command() {
        return new Decision(enabled, reason);
    }
}
