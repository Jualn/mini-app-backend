package cn.jualn.miniapp.module.points.model;

import cn.jualn.miniapp.common.time.PlatformTime;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Strict, non-coercing reads shared by command bodies and stored program documents. */
public final class PointsJsonFields {
    private PointsJsonFields() {}

    public static String text(JsonNode node, String field, int maximum) {
        JsonNode value = node.path(field);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > maximum) throw ServiceHoursProblems.invalid(field);
        return value.asText();
    }

    public static int positiveInt(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() <= 0) throw ServiceHoursProblems.invalid(field);
        return value.intValue();
    }

    public static String choice(JsonNode node, String field, Set<String> choices) {
        String value = text(node, field, 128);
        if (!choices.contains(value)) throw ServiceHoursProblems.invalid(field);
        return value;
    }

    public static void fields(JsonNode body, String... expected) {
        if (body == null || !body.isObject()) throw ServiceHoursProblems.invalid("");
        var allowed = Set.of(expected);
        var names = body.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) throw ServiceHoursProblems.invalid(name);
        }
    }

    public static List<JsonNode> array(JsonNode node, String field) {
        JsonNode values = node.path(field);
        if (!values.isArray() || values.isEmpty() || values.size() > 100) throw ServiceHoursProblems.invalid(field);
        var result = new ArrayList<JsonNode>(values.size());
        values.forEach(result::add);
        return result;
    }

    public static List<String> ids(JsonNode node, String field) {
        return ids(node, field, 100);
    }

    public static List<String> ids(JsonNode node, String field, int max) {
        var values = node.path(field);
        if (!values.isArray() || values.isEmpty() || values.size() > max) throw ServiceHoursProblems.invalid(field);
        var ids = new ArrayList<String>();
        var unique = new HashSet<String>();
        for (var value : values) {
            if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > 128
                    || !unique.add(value.asText())) throw ServiceHoursProblems.invalid(field);
            ids.add(value.asText());
        }
        return ids;
    }

    public static LocalDateTime instant(JsonNode body, String field) {
        try {
            return PlatformTime.fromApiToUtc(OffsetDateTime.parse(text(body, field, 60)))
                    .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        } catch (DateTimeParseException failure) {
            throw ServiceHoursProblems.invalid(field);
        }
    }

    public static void version(JsonNode body, long version) {
        if (!Long.toString(version).equals(text(body, "expectedVersion", 128))) throw ServiceHoursProblems.stale();
    }
}
