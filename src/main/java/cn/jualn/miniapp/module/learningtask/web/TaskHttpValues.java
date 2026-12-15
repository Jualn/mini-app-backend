package cn.jualn.miniapp.module.learningtask.web;

import cn.jualn.miniapp.config.TimeConfig;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

public final class TaskHttpValues {
    private TaskHttpValues() {}

    public static long taskId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id <= 0 || !Long.toString(id).equals(value)) {
                throw missing();
            }
            return id;
        } catch (NumberFormatException invalidId) {
            throw missing();
        }
    }

    public static LocalDateTime local(OffsetDateTime value) {
        return value == null ? null : LocalDateTime.ofInstant(value.toInstant(), TimeConfig.BUSINESS_ZONE);
    }

    public static String wire(LocalDateTime value) {
        return value == null ? null : value.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
