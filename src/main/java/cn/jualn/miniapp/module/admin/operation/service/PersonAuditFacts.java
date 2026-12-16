package cn.jualn.miniapp.module.admin.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Translate only confirmed owner history, never current Person state, into an auditable change. */
record PersonAuditFacts(String source, String kind, String factId, String user, JsonNode before, JsonNode after) {
    static PersonAuditFacts project(String operation, String aggregate, String resource,
                                    String before, String after, AuditFactJson facts) {
        String source = "BINDING".equals(aggregate) ? "BINDING" : "SCOPE".equals(aggregate) ? "SCOPE" :
                "MENTOR".equals(aggregate) ? "QUALIFICATION" : "PERSON".equals(aggregate) ?
                        (operation.toLowerCase(java.util.Locale.ROOT).contains("member") ? "MEMBERSHIP" : "QUALIFICATION") : null;
        if (source == null || "MENTOR".equals(aggregate) && !"changeMentorQualification".equals(operation)) return null;
        String kind = switch (source) {
            case "BINDING" -> "PERSON_BINDING";
            case "SCOPE" -> "SCOPE_GRANT";
            case "MEMBERSHIP" -> "MEMBERSHIP_CHANGE";
            default -> "QUALIFICATION_CHANGE";
        };
        JsonNode b = facts.decode(before), a = facts.decode(after);
        if ("QUALIFICATION".equals(source)) {
            if (b.hasNonNull("currentRecord")) b = b.get("currentRecord");
            if (a.hasNonNull("currentRecord")) a = a.get("currentRecord");
        }
        String user = text(a, "granteeUserId");
        if (user == null) user = text(a, "userId");
        String factId = resource;
        if ("QUALIFICATION".equals(source)) for (String field : List.of("qualificationId", "recordId")) {
            if (a.hasNonNull(field)) {
                factId = a.get(field).asText();
                break;
            }
            if (b.hasNonNull(field)) {
                factId = b.get(field).asText();
                break;
            }
        }
        return new PersonAuditFacts(source, kind, factId, user, b, a);
    }

    String action() {
        return before.isNull() ? "GRANT" : after.path("status").asText().equals("REVOKED") ? "REVOKE" : "CHANGE";
    }

    static Map<String, JsonNode> memberships(JsonNode value) {
        var result = new LinkedHashMap<String, JsonNode>();
        for (var member : value.path("currentMemberships"))
            if (member.hasNonNull("membershipId")) result.put(member.get("membershipId").asText(), member);
        return result;
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }
}
