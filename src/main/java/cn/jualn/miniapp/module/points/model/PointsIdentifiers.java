package cn.jualn.miniapp.module.points.model;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

/** Provider IDs must be positive, while opaque points IDs retain the original untrimmed value. */
public final class PointsIdentifiers {
    private PointsIdentifiers() {}

    public static String id() {
        return UUID.randomUUID().toString();
    }

    public static long numericId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // Invalid provider identifier.
        }
        throw ServiceHoursProblems.invalid("id");
    }

    public static String id(JsonNode body, String field) {
        return PointsJsonFields.text(body, field, 128);
    }

    public static String stringId(Long id) {
        return id == null ? null : id.toString();
    }
}
