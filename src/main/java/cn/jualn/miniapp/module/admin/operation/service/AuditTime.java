package cn.jualn.miniapp.module.admin.operation.service;

import cn.jualn.miniapp.common.time.PlatformTime;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;

/** UTC microsecond precision is preserved when projecting either recorded or coverage dates. */
public final class AuditTime {
    private AuditTime() {}

    public static String wire(LocalDateTime time) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(time.atOffset(ZoneOffset.UTC));
    }

    static String utcFactTime(String value) {
        try {
            return wire(PlatformTime.fromApiToUtc(OffsetDateTime.parse(value)));
        } catch (DateTimeParseException noOffset) {
            try {
                return wire(LocalDateTime.parse(value));
            } catch (DateTimeParseException legacy) {
                var format = new DateTimeFormatterBuilder().appendPattern("uuuu-MM-dd HH:mm:ss")
                        .appendFraction(java.time.temporal.ChronoField.NANO_OF_SECOND, 0, 9, true).toFormatter();
                return wire(LocalDateTime.parse(value, format));
            }
        }
    }
}
