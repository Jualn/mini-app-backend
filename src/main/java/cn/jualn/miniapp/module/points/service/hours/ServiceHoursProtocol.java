package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public final class ServiceHoursProtocol {
    static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    static final String RULE = "service-hours-r1";
    static final Set<String> CATEGORIES = Set.of("VOLUNTEERING", "DUTY_SERVICE", "SOCIAL_PRACTICE");

    private ServiceHoursProtocol() {}

    static ContractProblemException missing() {
        return new ContractProblemException(HttpStatus.NOT_FOUND, "/problems/not-found", "服务资源不存在");
    }

    public static ContractProblemException denied() {
        return new ContractProblemException(HttpStatus.FORBIDDEN, "/problems/forbidden", "当前身份无权执行服务操作");
    }

    public static ContractProblemException invalid(String field) {
        return ContractProblemException.validation(
                new ContractProblemException.Violation("body", "/" + field, "INVALID_VALUE", "服务请求参数不合法"));
    }

    static ContractProblemException state(String reason) {
        return ContractProblemException.conflict("service-state-conflict", reason);
    }

    static ContractProblemException stale() {
        return ContractProblemException.conflict("service-stale-version", "服务记录版本已变化");
    }

    static ContractProblemException duplicate() {
        return ContractProblemException.conflict("service-duplicate-record", "已存在同一服务记录或待核对的重复记录");
    }

    static String id() {
        return UUID.randomUUID().toString();
    }

    static long numericId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // Invalid provider identifier.
        }
        throw invalid("id");
    }

    static String id(JsonNode body, String field) {
        return text(body, field, 128);
    }

    static String text(JsonNode node, String field, int maximum) {
        JsonNode value = node.path(field);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > maximum) throw invalid(field);
        return value.asText();
    }

    static int minutes(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() <= 0) throw invalid(field);
        return value.intValue();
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

    static List<JsonNode> array(JsonNode node, String field) {
        JsonNode values = node.path(field);
        if (!values.isArray() || values.isEmpty() || values.size() > 100) throw invalid(field);
        var result = new ArrayList<JsonNode>(values.size());
        values.forEach(result::add);
        return result;
    }

    static List<String> ids(JsonNode node, String field) {
        return ids(node, field, 100);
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

    public static LocalDate date(String value, String field) {
        if (value == null) return null;
        try {
            LocalDate result = LocalDate.parse(value);
            if (result.getYear() < 1000 || result.getYear() > 9999) throw invalid(field);
            return result;
        } catch (DateTimeParseException failure) {
            throw invalid(field);
        }
    }

    static LocalDateTime instant(JsonNode body, String field) {
        try {
            return OffsetDateTime.parse(text(body, field, 60)).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime()
                    .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        } catch (DateTimeParseException failure) {
            throw invalid(field);
        }
    }

    static Integer recognizedMinutes(JsonNode body, String field, String category) {
        if (!body.has(field) && "SOCIAL_PRACTICE".equals(category)) return null;
        return minutes(body, field);
    }

    static LocalDateTime start(LocalDate date) {
        return date.atStartOfDay(SHANGHAI).toInstant().atOffset(ZoneOffset.UTC).toLocalDateTime();
    }

    static LocalDate shanghaiDate(LocalDateTime utc) {
        return utc.toInstant(ZoneOffset.UTC).atZone(SHANGHAI).toLocalDate();
    }

    static String wireTime(LocalDateTime utc) {
        return utc == null ? null : utc.toInstant(ZoneOffset.UTC).toString();
    }

    static void version(JsonNode body, long version) {
        if (!Long.toString(version).equals(text(body, "expectedVersion", 128))) throw stale();
    }

    static Map<String,Object> wire(Object... nameValuePairs) {
        var result = new LinkedHashMap<String,Object>();
        for (int i = 0; i < nameValuePairs.length; i += 2) {
            if (nameValuePairs[i + 1] != null) result.put((String) nameValuePairs[i], nameValuePairs[i + 1]);
        }
        return result;
    }

    static String stringId(Long id) {
        return id == null ? null : id.toString();
    }

    static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static JsonNode canonical(JsonNode node) {
        if (node == null) return JsonNodeFactory.instance.nullNode();
        if (node.isObject()) {
            var names = new TreeSet<String>();
            node.fieldNames().forEachRemaining(names::add);
            var sorted = JsonNodeFactory.instance.objectNode();
            names.forEach(name -> sorted.set(name, canonical(node.get(name))));
            return sorted;
        }
        if (!node.isArray()) return node;
        var array = JsonNodeFactory.instance.arrayNode();
        node.forEach(value -> array.add(canonical(value)));
        return array;
    }
}
