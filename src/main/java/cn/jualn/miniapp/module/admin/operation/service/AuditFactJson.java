package cn.jualn.miniapp.module.admin.operation.service;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.util.List;
import lombok.RequiredArgsConstructor;

import static cn.jualn.miniapp.module.admin.operation.service.AuditTime.utcFactTime;

/** Projection-only codec. Never serialize an owner's raw change or request into an audit event. */
@RequiredArgsConstructor
final class AuditFactJson {
    private final ObjectMapper json;

    /**
     * Closed allowlist; identifiers/codes originate from the owner's typed facts, never a raw command.
     */
    JsonNode state(JsonNode input) {
        if (input == null || input.isNull()) return NullNode.instance;
        var output = json.createObjectNode();
        for (String key : List.of("status", "dutyCode", "qualificationCode", "roleCode", "targets", "audienceTargets", "validFrom", "expiresAt", "assignmentIds", "scopeGrantIds", "delegationAuthorityId", "bindingId", "membershipId"))
            if (input.has(key)) {
                var value = input.get(key);
                if ("validFrom".equals(key) && value.isNull()) continue;
                output.set(key, value);
            }
        if (!output.hasNonNull("status")) {
            if (input.hasNonNull("qualificationStatus")) output.set("status", input.get("qualificationStatus"));
            else if (input.hasNonNull("grantedAt"))
                output.put("status", input.hasNonNull("revokedAt") ? "REVOKED" : "ACTIVE");
            else if (input.hasNonNull("presence")) output.set("status", input.get("presence"));
            else output.put("status", "RECORDED");
        }
        if (input.has("validUntil") && !output.has("expiresAt")) output.set("expiresAt", input.get("validUntil"));
        if (input.hasNonNull("target")) output.set("targets", tree(List.of(input.get("target"))));
        if (input.hasNonNull("scopeGrantId"))
            output.set("scopeGrantIds", tree(List.of(input.get("scopeGrantId").asText())));
        if (input.hasNonNull("currentMemberships")) {
            var targets = json.createArrayNode();
            for (var membership : input.path("currentMemberships")) {
                var target = json.createObjectNode();
                target.put("type", "ORGANIZATION");
                target.set("organizationId", membership.get("organizationId"));
                targets.add(target);
            }
            output.set("targets", targets);
            output.put("status", targets.isEmpty() ? "NONE" : "RECORDED");
        }
        if (input.hasNonNull("stageId")) output.set("qualificationCode", input.get("stageId"));
        if (input.hasNonNull("qualificationStatus")) output.put("qualificationCode", "MENTOR");
        for (String field : List.of("validFrom", "expiresAt"))
            if (output.hasNonNull(field)) output.put(field, utcFactTime(output.get(field).asText()));
        return output;
    }

    private static final ObjectMapper FACTS = new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    JsonNode tree(Object value) {
        return value == null ? NullNode.instance : FACTS.valueToTree(value);
    }

    JsonNode decode(String value) {
        if (value == null) return NullNode.instance;
        try {
            return json.readTree(value);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Invalid owner audit fact", e);
        }
    }

    ObjectNode actor(long user) {
        var n = json.createObjectNode();
        n.put("type", user == 0 ? "SYSTEM" : "USER");
        if (user != 0) n.put("userId", Long.toString(user));
        return n;
    }
}
