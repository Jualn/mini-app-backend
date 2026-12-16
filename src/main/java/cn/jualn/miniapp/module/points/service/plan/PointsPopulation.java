package cn.jualn.miniapp.module.points.service.plan;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.databind.JsonNode;

/** The same population rules apply to individual scoring, change previews and report rosters. */
public final class PointsPopulation {
    private PointsPopulation() {}

    public static boolean includes(JsonNode filter, String field, Object value) {
        if (!filter.has(field)) return true;
        for (var entry : filter.path(field)) if (entry.asText().equals(String.valueOf(value))) return true;
        return false;
    }

    public static boolean unknown(JsonNode filter, ServiceHoursMapper.Profile p) {
        return filter.has("stageIds") && (p == null || p.stageId() == null)
                || filter.has("cohortIds") && (p == null || p.cohortId() == null)
                || filter.has("majorClasses") && (p == null || p.majorClass() == null)
                || (filter.has("admissionYears") || filter.has("excludedAdmissionYears"))
                && (p == null || p.admissionYear() == null);
    }

    public static boolean matches(JsonNode filter, String person, ServiceHoursMapper.Profile p) {
        if (filter.has("excludedPersonIds") && includes(filter, "excludedPersonIds", person)) return false;
        if (p == null) return !filter.has("stageIds") && !filter.has("admissionYears") && !filter.has("excludedAdmissionYears")
                && !filter.has("cohortIds") && !filter.has("majorClasses");
        return includes(filter,"stageIds",p.stageId()) && includes(filter,"cohortIds",p.cohortId())
                && includes(filter,"admissionYears",p.admissionYear()) && includes(filter,"majorClasses",p.majorClass())
                && (!filter.has("excludedAdmissionYears") || p.admissionYear() != null
                && !includes(filter,"excludedAdmissionYears",p.admissionYear()));
    }
}
