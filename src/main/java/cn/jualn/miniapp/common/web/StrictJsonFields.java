package cn.jualn.miniapp.common.web;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

/** Strict JSON field validation shared by content boundaries. Keeps ECMAScript whitespace and API violations. */
public final class StrictJsonFields {
    private StrictJsonFields() {}

    public static String text(JsonNode value, int min, int max, String p, boolean nonblank) {
        if (value == null || !value.isTextual() || length(value.asText()) < min || length(value.asText()) > max || (nonblank && blank(value.asText())))
            invalid(p, "Invalid text length or value");
        if (value.asText().codePoints().anyMatch(c -> c >= 0xd800 && c <= 0xdfff)) invalid(p, "Invalid Unicode text");
        return value.asText();
    }

    public static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    /**
     * Matches JSON Schema's ECMAScript whitespace, including NBSP and BOM.
     */
    public static boolean blank(String value) {
        return value.codePoints().allMatch(StrictJsonFields::whitespace);
    }

    public static String trim(String value) {
        int start = 0, end = value.length();
        while (start < end && whitespace(value.codePointAt(start)))
            start += Character.charCount(value.codePointAt(start));
        while (end > start && whitespace(value.codePointBefore(end)))
            end -= Character.charCount(value.codePointBefore(end));
        return value.substring(start, end);
    }

    private static boolean whitespace(int c) {
        return (c >= 9 && c <= 13) || c == 0x20 || c == 0xa0 || c == 0x1680 || (c >= 0x2000 && c <= 0x200a)
                || c == 0x2028 || c == 0x2029 || c == 0x202f || c == 0x205f || c == 0x3000 || c == 0xfeff;
    }

    public static long id(JsonNode value, String p) {
        if (value == null || !value.isTextual() || length(value.asText()) < 1 || length(value.asText()) > 128)
            invalid(p, "Invalid resource ID");
        try {
            if (!value.asText().matches("[1-9][0-9]*")) throw new IllegalArgumentException();
            return Long.parseLong(value.asText());
        } catch (IllegalArgumentException e) {
            throw ContractProblemException.validation(new ContractProblemException.Violation("body", p, "INVALID_REFERENCE", "Resource reference is unavailable"));
        }
    }

    public static void object(JsonNode value, String p, Set<String> allowed, Set<String> required) {
        if (value == null || !value.isObject()) invalid(p, "Object required");
        value.fieldNames().forEachRemaining(name -> {
            if (!allowed.contains(name)) invalid(p + "/" + name, "Unknown property");
        });
        for (String name : required) if (!value.has(name)) invalid(p + "/" + name, "Required property");
    }

    public static void invalid(String p, String detail) {
        throw invalidProblem(p, detail);
    }

    public static void invalidQuery(String p, String detail) {
        throw ContractProblemException.validation(new ContractProblemException.Violation("query", p, "INVALID_VALUE", detail));
    }

    public static ContractProblemException invalidProblem(String p, String detail) {
        return ContractProblemException.validation(new ContractProblemException.Violation("body", p, "INVALID_VALUE", detail));
    }
}
