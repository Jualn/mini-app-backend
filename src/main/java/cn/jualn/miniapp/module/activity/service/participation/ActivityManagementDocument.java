package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;

/** Strict readers and historical failure representation for Activity management documents. */
final class ActivityManagementDocument {
    private ActivityManagementDocument() {}

    static JsonNode parse(ObjectMapper json, String raw) {
        if (raw == null) return null;
        try { return json.readTree(raw); }
        catch (JsonProcessingException error) { throw new IllegalStateException("Unreadable credit evidence", error); }
    }

    static ContractProblemException missing() {
        return ContractProblemException.notFound("服务资源不存在");
    }

    static ContractProblemException denied() {
        return ContractProblemException.forbidden("当前身份无权执行服务操作");
    }

    static ContractProblemException invalid(String field) {
        return ContractProblemException.validation(
                new ContractProblemException.Violation("body", "/" + field, "INVALID_VALUE", "服务请求参数不合法"));
    }

    static ContractProblemException state(String reason) {
        return ContractProblemException.conflict("service-state-conflict", reason);
    }

    static String id(JsonNode body, String field) {
        return text(body, field, 128);
    }

    static String text(JsonNode node, String field, int maximum) {
        JsonNode value = node.path(field);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > maximum) throw invalid(field);
        return value.asText();
    }

    static String choice(JsonNode node, String field, Set<String> choices) {
        String value = text(node, field, 128);
        if (!choices.contains(value)) throw invalid(field);
        return value;
    }

    static void fields(JsonNode body, String... expected) {
        if (body == null || !body.isObject()) throw invalid("");
        var allowed = Set.of(expected);
        var names = body.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) throw invalid(name);
        }
    }

    static List<String> ids(JsonNode node, String field, int max) {
        var values = node.path(field);
        if (!values.isArray() || values.isEmpty() || values.size() > max) throw invalid(field);
        var ids = new ArrayList<String>();
        var unique = new HashSet<String>();
        for (var value : values) {
            if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > 128
                    || !unique.add(value.asText())) throw invalid(field);
            ids.add(value.asText());
        }
        return ids;
    }

    static Map<String,Object> wire(Object... nameValuePairs) {
        var result = new LinkedHashMap<String,Object>();
        for (int i = 0; i < nameValuePairs.length; i += 2) {
            if (nameValuePairs[i + 1] != null) result.put((String) nameValuePairs[i], nameValuePairs[i + 1]);
        }
        return result;
    }
}
