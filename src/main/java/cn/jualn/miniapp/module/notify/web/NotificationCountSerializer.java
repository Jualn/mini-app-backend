package cn.jualn.miniapp.module.notify.web;

/** Counts are Contract integers; the global Long serializer is reserved for identity compatibility. */
public final class NotificationCountSerializer extends com.fasterxml.jackson.databind.ser.std.NumberSerializer {
    public NotificationCountSerializer() { super(Long.class); }
}
