package cn.jualn.miniapp.module.learningtask.web;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

public final class TaskRequestJson {
    private TaskRequestJson() {}

    public static void object(JsonNode node, String field, Set<String> fields) {
        if (node == null || !node.isObject()) {
            throw invalid(field);
        }
        for (var names = node.fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (!fields.contains(name)) {
                throw invalid(field.isEmpty() ? name : field + "/" + name);
            }
        }
    }

    public static String text(JsonNode node, String field, int minimum, int maximum, boolean nonBlank) {
        if (node == null || !node.isTextual()) {
            throw invalid(field);
        }
        String value = node.textValue();
        int size = value.codePointCount(0, value.length());
        if (size < minimum || size > maximum || (nonBlank && value.codePoints().allMatch(
                point -> Character.isWhitespace(point) || Character.isSpaceChar(point) || point == 0xFEFF))) {
            throw invalid(field);
        }
        return value;
    }

    public static boolean bool(JsonNode node, String field) {
        if (node == null || !node.isBoolean()) {
            throw invalid(field);
        }
        return node.booleanValue();
    }

    public static int integer(JsonNode node, String field, int minimum, int maximum) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToInt() ||
                node.intValue() < minimum || node.intValue() > maximum) {
            throw invalid(field);
        }
        return node.intValue();
    }

    public static String id(JsonNode node, String field) {
        return text(node, field, 1, 128, false);
    }

    public static List<String> strings(JsonNode node, String field, int minimum, int maximum, int maxLength) {
        if (node == null || !node.isArray() || node.size() < minimum || node.size() > maximum) {
            throw invalid(field);
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            values.add(text(item, field, 1, maxLength, false));
        }
        if (new HashSet<>(values).size() != values.size()) {
            throw invalid(field);
        }
        return List.copyOf(values);
    }

    public static OffsetDateTime time(JsonNode node) {
        String value = text(node, "firstDeadline", 1, 128, false);
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}[Tt]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?(?:[Zz]|[+-]\\d{2}:\\d{2})")) {
            throw invalid("firstDeadline");
        }
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException invalidTime) {
            throw invalid("firstDeadline");
        }
    }

    public static void closed(JsonNode root, Set<String> fields) {
        if (!root.isObject()) {
            throw invalid("body");
        }
        root.fieldNames().forEachRemaining(name -> {
            if (!fields.contains(name)) {
                throw invalid(name);
            }
        });
    }
}
