package cn.jualn.miniapp.common.web;

import org.slf4j.MDC;

/** Compatibility representation for routes which still expose the established success envelope. */
public record LegacySuccess<T>(int code, String message, T data, long timestamp, String traceId) {
    public static <T> LegacySuccess<T> of(T data) {
        return new LegacySuccess<>(200, "success", data, System.currentTimeMillis(), MDC.get("traceId"));
    }
}
