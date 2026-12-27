package cn.jualn.miniapp.module.points.api;

import java.time.LocalDateTime;
import java.util.Set;

/** Common evidence rules for service providers. All instants are server UTC at database precision. */
public final class ServiceAttendancePolicy {
    private ServiceAttendancePolicy() {}

    public static final Set<String> METHODS = Set.of("MANUAL", "SELF", "QR_IN", "QR_IN_OUT");
    public static final int MAX_HELPERS = 10;

    public static boolean compatible(String mode, String method) {
        return switch (mode) {
            case "FIXED", "MANUAL" -> METHODS.contains(method);
            case "CHECK_IN_OUT" -> checksOut(method);
            default -> false;
        };
    }

    public static boolean qr(String method) {
        return "QR_IN".equals(method) || "QR_IN_OUT".equals(method);
    }

    public static boolean checksOut(String method) {
        return "SELF".equals(method) || "QR_IN_OUT".equals(method);
    }

    public static LocalDateTime availableAt(String method, LocalDateTime end) {
        if (end == null || !checksOut(method)) return end;
        // The final checkout instant is inclusive.
        return ("QR_IN_OUT".equals(method) ? end.plusMinutes(15) : end).plusNanos(1_000);
    }

    public static boolean accepts(String method, LocalDateTime start, LocalDateTime end,
                                  boolean out, LocalDateTime now) {
        if ("MANUAL".equals(method) || start == null || end == null) return false;
        if (now.isBefore(qr(method) ? start.minusMinutes(15) : start)) return false;
        return out ? checksOut(method) && now.isBefore(availableAt(method, end)) : now.isBefore(end);
    }
}
