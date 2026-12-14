package cn.jualn.miniapp.common.time;

import cn.jualn.miniapp.config.TimeConfig;

import java.time.*;
import java.time.format.DateTimeFormatter;

/**
 * Centralized time conversion methods for the dual-zone storage model.
 * <p>
 * Business datetime (Asia/Shanghai) DATETIME columns ↔ Java types for API output.
 * UTC DATETIME(6) columns ↔ Java types for API output.
 * <p>
 * All conversion methods use {@link TimeConfig#BUSINESS_ZONE} as the platform
 * business timezone. No module should implement its own conversion between
 * these storage formats and wire formats.
 */
public final class PlatformTime {

    private PlatformTime() {}

    // ---- Business datetime (Asia/Shanghai DATETIME) conversions ----

    /**
     * Converts a business-time DATETIME column value to an {@link OffsetDateTime}
     * for API output with +08:00 offset.
     */
    public static OffsetDateTime toApi(LocalDateTime businessTime) {
        if (businessTime == null) return null;
        return businessTime.atOffset(TimeConfig.BUSINESS_ZONE.getRules().getOffset(businessTime));
    }

    /**
     * Converts an API input (RFC 3339 with offset) to a business-time
     * DATETIME column value.
     */
    public static LocalDateTime fromApi(OffsetDateTime apiTime) {
        if (apiTime == null) return null;
        return apiTime.atZoneSameInstant(TimeConfig.BUSINESS_ZONE).toLocalDateTime();
    }

    /**
     * Business datetime formatted as "yyyy-MM-dd HH:mm:ss" for legacy endpoints.
     */
    public static String formatLegacy(LocalDateTime businessTime) {
        if (businessTime == null) return null;
        return businessTime.format(FORMAT_LEGACY);
    }

    // ---- UTC DATETIME(6) conversions ----

    /**
     * Converts a UTC DATETIME(6) column value to an {@link Instant} for API output.
     */
    public static Instant toInstant(LocalDateTime utcTime) {
        if (utcTime == null) return null;
        return utcTime.toInstant(ZoneOffset.UTC);
    }

    /**
     * Converts an {@link Instant} to a UTC DATETIME(6) column value.
     */
    public static LocalDateTime fromInstant(Instant instant) {
        if (instant == null) return null;
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    // ---- Current time helpers (use injected Clock) ----

    /**
     * Current business datetime from the injected Clock.
     */
    public static LocalDateTime businessNow(Clock clock) {
        return LocalDateTime.ofInstant(clock.instant(), TimeConfig.BUSINESS_ZONE);
    }

    /**
     * Current UTC datetime from the injected Clock (for DATETIME(6) columns).
     */
    public static LocalDateTime utcNow(Clock clock) {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    // ---- Date-only ----

    /**
     * Current business date from the injected Clock.
     */
    public static LocalDate businessToday(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), TimeConfig.BUSINESS_ZONE);
    }

    // ---- Cross-zone conversions (business ↔ UTC) ----

    /**
     * Converts a business-time DATETIME column value to a UTC DATETIME(6) value.
     * Used when business data must be compared with UTC-owned data (RBAC, Person, Points).
     */
    public static LocalDateTime toUtc(LocalDateTime businessTime) {
        if (businessTime == null) return null;
        return businessTime.atZone(TimeConfig.BUSINESS_ZONE)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }

    /**
     * Converts a UTC DATETIME(6) column value to a business-time DATETIME value.
     * Used for display or comparison with business-time data.
     */
    public static LocalDateTime fromUtc(LocalDateTime utcTime) {
        if (utcTime == null) return null;
        return utcTime.atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(TimeConfig.BUSINESS_ZONE)
                .toLocalDateTime();
    }

    /**
     * Normalizes an API input (RFC 3339 with offset) to a UTC DATETIME(6) column value.
     */
    public static LocalDateTime fromApiToUtc(OffsetDateTime apiTime) {
        if (apiTime == null) return null;
        return apiTime.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    // ---- ISO string formatting ----

    /**
     * Formats a business-time datetime as an ISO-8601 string with +08:00 offset
     * (e.g. "2027-03-20T09:00:00+08:00").
     */
    public static String formatBusinessIso(LocalDateTime businessTime) {
        if (businessTime == null) return null;
        return toApi(businessTime).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    // ---- Legacy format ----

    /** Format pattern for legacy endpoints ("yyyy-MM-dd HH:mm:ss"). */
    public static final DateTimeFormatter FORMAT_LEGACY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
}