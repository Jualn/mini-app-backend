package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Session;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.AttendanceMode;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.SessionArrangement;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;

/** Strict standalone arrangement decoding and shared conversion to the Points persistence row. */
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
                var minutes = rule.path("minutes");
                if (!minutes.isIntegralNumber() || !minutes.canConvertToInt()) throw invalid("minutes");
                fixed = minutes.intValue();
            }
            case "CHECK_IN_OUT" -> {
                fields(rule, "mode", "startsAt", "endsAt");
                starts = instant(rule, "startsAt");
                ends = instant(rule, "endsAt");
            }
            default -> fields(rule, "mode");
        }
        return create(itemId, new SessionArrangement(title, date, AttendanceMode.valueOf(mode), fixed, starts, ends));
    }

    public static Session create(String itemId, SessionArrangement arrangement) {
        return new Session(id(), itemId, arrangement.title(), arrangement.date(), arrangement.date(), null,
                arrangement.mode().name(), arrangement.fixedMinutes(), arrangement.starts(), arrangement.ends(), "ACTIVE");
    }

}
