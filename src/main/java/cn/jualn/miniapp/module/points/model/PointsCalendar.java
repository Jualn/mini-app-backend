package cn.jualn.miniapp.module.points.model;

import cn.jualn.miniapp.common.time.PlatformTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

/** Business dates are Shanghai dates; timestamps and frozen receipts are UTC DATETIME(6) values. */
public final class PointsCalendar {
    private PointsCalendar() {}

    public static LocalDate date(String value, String field) {
        if (value == null) return null;
        try {
            LocalDate result = LocalDate.parse(value);
            if (result.getYear() < 1000 || result.getYear() > 9999) throw ServiceHoursProblems.invalid(field);
            return result;
        } catch (DateTimeParseException failure) {
            throw ServiceHoursProblems.invalid(field);
        }
    }

    public static void checkRange(LocalDate from, LocalDate through) {
        if (from != null && through != null && from.isAfter(through)) throw ServiceHoursProblems.invalid("through");
    }

    public static LocalDateTime start(LocalDate date) {
        return PlatformTime.toUtc(date.atStartOfDay());
    }

    public static LocalDate shanghaiDate(LocalDateTime utc) {
        return PlatformTime.fromUtc(utc).toLocalDate();
    }

    public static String wireTime(LocalDateTime utc) {
        return utc == null ? null : PlatformTime.toInstant(utc).toString();
    }
}
