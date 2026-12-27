package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.model.PointsJsonFields;
import cn.jualn.miniapp.module.points.model.ServiceHoursProblems;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

/** The service owner decides which category may be recognized without minutes. */
public final class ServiceRecognition {
    private ServiceRecognition() {}

    static final String RULE = "service-hours-r1";
    public static final Set<String> CATEGORIES = Set.of("VOLUNTEERING", "DUTY_SERVICE", "SOCIAL_PRACTICE");

    static String category(String category) {
        if (category != null && !CATEGORIES.contains(category)) throw ServiceHoursProblems.invalid("category");
        return category;
    }

    static boolean canSetMinutes(String rosterSource, String mode, Integer candidate) {
        return "VOLUNTEER_SCHEDULE".equals(rosterSource) || "DUTY_PLAN".equals(rosterSource)
                || "DIRECT".equals(rosterSource) && "CHECK_IN_OUT".equals(mode) && candidate == null;
    }

    static Integer recognizedMinutes(JsonNode body, String field, String category) {
        if (!body.has(field) && "SOCIAL_PRACTICE".equals(category)) return null;
        return PointsJsonFields.positiveInt(body, field);
    }
}
