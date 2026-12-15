package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Session;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProtocol.*;

/** Strict decoding for the persisted service arrangement used by both scheduling entrypoints. */
public final class ServiceSessionArrangement {
    private ServiceSessionArrangement() {}

    public static Session decode(String itemId, JsonNode body) {
        fields(body,"title","date","attendanceRule");
        String title = text(body, "title", 200);
        LocalDate date = date(text(body, "date", 10), "date");
        var rule = body.path("attendanceRule");
        String mode = choice(rule, "mode", Set.of("MANUAL", "FIXED", "CHECK_IN_OUT"));
        Integer fixed = null;
        LocalDateTime starts = null;
        LocalDateTime ends = null;
        switch (mode) {
            case "FIXED" -> {
                fields(rule, "mode", "minutes");
                fixed = minutes(rule, "minutes");
            }
            case "CHECK_IN_OUT" -> {
                fields(rule, "mode", "startsAt", "endsAt");
                starts = instant(rule, "startsAt");
                ends = instant(rule, "endsAt");
                if (!ends.isAfter(starts) || !shanghaiDate(starts).equals(date)) throw invalid("attendanceRule");
            }
            default -> fields(rule, "mode");
        }
        return new Session(id(), itemId, title, date, date, null, mode, fixed, starts, ends, "ACTIVE");
    }

}
