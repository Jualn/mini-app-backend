package cn.jualn.miniapp.module.points.service.participation;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;

/** Strict request normalization; user-controlled property names and values are not echoed. */
record ParticipationPersonSearch(String duty, String purpose, String organization, String category,
                                 String q, String searchBy, List<String> stageIds, List<String> cohortIds,
                                 List<Integer> admissionYears, List<String> personIds, int limit, String cursor) {
    private static final Set<String> PURPOSES = Set.of("PERSON", "RESPONSIBLE", "ATTENDANCE");
    private static final Set<String> CATEGORIES = Set.of("VOLUNTEERING", "SOCIAL_PRACTICE", "DUTY_SERVICE");
    private static final Set<String> MODES = Set.of("NAME", "NAME_OR_STUDENT_NUMBER");
    private static final Set<String> STAGES = Set.of("PARTY_ACTIVIST", "PARTY_DEVELOPMENT_CANDIDATE", "PROBATIONARY_PARTY_MEMBER", "FULL_PARTY_MEMBER");
    private static final Set<String> FIELDS = Set.of("dutyCode", "purpose", "organizationId", "category",
            "q", "searchBy", "stageIds", "cohortIds", "admissionYears", "personIds", "limit", "cursor");

    static ParticipationPersonSearch decode(JsonNode body) {
        if (body == null || !body.isObject()) throw invalid("");
        var fields = body.fieldNames();
        while (fields.hasNext()) if (!FIELDS.contains(fields.next())) throw invalid("");
        String duty = text(body, "dutyCode", 128);
        String purpose = choice(body, "purpose", PURPOSES);
        String organization = text(body, "organizationId", 128);
        String category = body.has("category") ? choice(body, "category", CATEGORIES) : null;
        if (!"PERSON".equals(purpose) && category == null) throw invalid("category");
        String q = body.has("q") ? text(body, "q", 100)
                .replaceAll("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$", "") : null;
        if (q != null && q.isBlank()) throw invalid("q");
        if (body.has("searchBy") && q == null) throw invalid("searchBy");
        String searchBy = body.has("searchBy") ? choice(body, "searchBy", MODES) : "NAME";
        List<String> stages = strings(body, "stageIds", 4);
        if (!STAGES.containsAll(stages)) throw invalid("stageIds");
        List<String> cohorts = strings(body, "cohortIds", 100);
        List<Integer> years = body.has("admissionYears") ? years(body) : List.of();
        List<String> persons = strings(body, "personIds", 100);
        if (!persons.isEmpty() && (q != null || body.has("searchBy")
                || !stages.isEmpty() || !cohorts.isEmpty() || !years.isEmpty())) throw invalid("personIds");
        int limit = body.has("limit") ? positiveInt(body, "limit") : 50;
        if (limit > 100) throw invalid("limit");
        String cursor = body.has("cursor") ? text(body, "cursor", 1024) : null;
        return new ParticipationPersonSearch(duty, purpose, organization, category, q, searchBy,
                stages, cohorts, years, persons, limit, cursor);
    }

    private static List<String> strings(JsonNode body, String field, int max) {
        return body.has(field) ? ids(body, field, max).stream().sorted().toList() : List.of();
    }

    private static List<Integer> years(JsonNode body) {
        var result = new TreeSet<Integer>();
        for (var year : array(body, "admissionYears")) {
            if (!year.isIntegralNumber() || !year.canConvertToInt() || year.intValue() < 1000
                    || year.intValue() > 9999 || !result.add(year.intValue())) throw invalid("admissionYears");
        }
        return List.copyOf(result);
    }
}
