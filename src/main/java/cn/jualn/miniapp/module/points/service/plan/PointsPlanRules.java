package cn.jualn.miniapp.module.points.service.plan;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;

public final class PointsPlanRules {
    private static final Set<String> HISTORY = Set.of("MEMBERSHIP_PERIOD_ONLY", "AUTHORIZED_PERSON_HISTORY");

    private PointsPlanRules() {}

    static void validate(JsonNode policy) {
        choice(policy, "historyVisibility", HISTORY);
        var settings = policy.path("settings");
        fields(settings, "population", "volunteerEvidence", "dutyEvidence", "practiceHosts",
                "recognitionWorkdays", "awardPeriod", "learningDeadline");
        choice(settings, "volunteerEvidence", Set.of("HOST_NOTICE_SELF_REGISTRATION_ATTENDANCE", "VERIFIED_ATTENDANCE"));
        choice(settings, "dutyEvidence", Set.of("SCHEDULE_AND_ATTENDANCE"));
        choice(settings, "awardPeriod", Set.of("PARTICIPATION_DATE", "UPGRADE_DELTA"));
        choice(settings, "learningDeadline", Set.of("ON_TIME_ONLY", "AUTHORIZED_EXTENSION"));
        if (positiveInt(settings, "recognitionWorkdays") > 365) throw invalid("recognitionWorkdays");
        if (settings.has("practiceHosts") && !Set.of("BRANCH", "COLLEGE", "SCHOOL")
                .containsAll(ids(settings, "practiceHosts", 3))) throw invalid("practiceHosts");
        if (settings.has("population")) population(settings.path("population"));
        var rules = array(policy, "rules");
        if (rules.isEmpty() || rules.size() > 50) throw invalid("rules");

        var projects = new HashSet<String>();
        for (JsonNode rule : rules) {
            String project = text(rule, "project", 55);
            if (!projects.add(project)) throw invalid("rules");
            switch (project) {
                case "VOLUNTEERING", "DUTY_SERVICE" -> {
                    fields(rule, "project", "kind", "minutesPerPoint");
                    choice(rule, "kind", Set.of("AGGREGATE_MINUTES"));
                    positiveInt(rule, "minutesPerPoint");
                }
                case "LEARNING_TASK" -> {
                    fields(rule, "project", "kind", "points");
                    choice(rule, "kind", Set.of("APPROVED_TASK"));
                    decimal(rule, "points");
                }
                case "SOCIAL_PRACTICE" -> {
                    fields(rule, "project", "kind", "basePoints", "thresholdMinutes", "minutesPerPoint", "maxPoints");
                    choice(rule, "kind", Set.of("PER_OCCURRENCE"));
                    decimal(rule, "basePoints");
                    decimal(rule, "maxPoints");
                    positiveInt(rule, "thresholdMinutes");
                    positiveInt(rule, "minutesPerPoint");
                }
                case "COMPETITION" -> validateCompetition(rule);
                default -> {
                    if (!project.matches("CUSTOM_[A-Z0-9_]{1,48}")) throw invalid("project");
                    fields(rule, "project", "name", "source", "kind", "points");
                    text(rule, "name", 100);
                    choice(rule, "source", Set.of("VOLUNTEERING", "DUTY_SERVICE", "SOCIAL_PRACTICE", "LEARNING_TASK"));
                    choice(rule, "kind", Set.of("FIXED_PER_COMPLETION"));
                    decimal(rule, "points");
                }
            }
        }

        var classifications = policy.path("classificationRules");
        if (!classifications.isArray() || classifications.size() > 1225) throw invalid("classificationRules");
        var pairs = new HashSet<Set<String>>();
        var priorities = new HashMap<String, Set<String>>();
        for (JsonNode classification : classifications) {
            fields(classification, "projects", "resolution");
            var pair = ids(classification, "projects");
            if (pair.size() != 2 || !projects.containsAll(pair) || !pairs.add(Set.copyOf(pair)))
                throw invalid("classificationRules");
            if ("PREFER_FIRST".equals(choice(classification, "resolution", Set.of("ALLOW_BOTH", "PREFER_FIRST"))))
                priorities.computeIfAbsent(pair.get(0), ignored -> new HashSet<>()).add(pair.get(1));
        }
        var complete = new HashSet<String>();
        for (String project : projects) checkPriority(project, priorities, new HashSet<>(), complete);
    }

    public static void population(JsonNode filter) {
        fields(filter, "stageIds", "cohortIds", "admissionYears", "excludedAdmissionYears", "majorClasses", "excludedPersonIds");
        if (filter.isEmpty()) throw invalid("population");
        if (filter.has("stageIds") && !Set.of("PARTY_ACTIVIST", "PARTY_DEVELOPMENT_CANDIDATE",
                "PROBATIONARY_PARTY_MEMBER", "FULL_PARTY_MEMBER").containsAll(ids(filter, "stageIds", 4)))
            throw invalid("stageIds");
        if (filter.has("cohortIds")) ids(filter, "cohortIds");
        if (filter.has("excludedPersonIds")) ids(filter, "excludedPersonIds", Integer.MAX_VALUE);
        for (String field : Set.of("admissionYears", "excludedAdmissionYears", "majorClasses")) {
            if (!filter.has(field)) continue;
            var values = filter.path(field);
            if (!values.isArray() || values.isEmpty()) throw invalid(field);
            var seen = new HashSet<String>();
            for (var value : values) {
                if (!seen.add(value.asText())) throw invalid(field);
                if ("majorClasses".equals(field)) {
                    if (!value.isTextual() || value.asText().isEmpty() || value.asText().length() > 200) throw invalid(field);
                } else if (!value.isIntegralNumber() || !value.canConvertToInt()
                        || value.intValue() < 1000 || value.intValue() > 9999) throw invalid(field);
            }
        }
    }

    private static void checkPriority(String project, Map<String, Set<String>> priorities, Set<String> visiting,
                                      Set<String> complete) {
        if (complete.contains(project)) return;
        if (!visiting.add(project)) throw conflict("points-policy-mismatch", "积分项目优先规则互相矛盾");
        for (String lower : priorities.getOrDefault(project, Set.of()))
            checkPriority(lower, priorities, visiting, complete);
        visiting.remove(project);
        complete.add(project);
    }

    private static void validateCompetition(JsonNode rule) {
        fields(rule, "project", "kind", "participationPoints", "schoolAwardPoints", "provincialAwardPoints",
                "nationalAwardPoints", "collegeAwardPoints", "acceptedEventTypes", "evidenceRequirements");
        choice(rule, "kind", Set.of("BEST_AWARD"));
        for (String field : Set.of("participationPoints", "schoolAwardPoints", "provincialAwardPoints", "nationalAwardPoints"))
            decimal(rule, field);
        if (rule.has("collegeAwardPoints")) decimal(rule, "collegeAwardPoints");
        if (rule.has("evidenceRequirements")) text(rule, "evidenceRequirements", 2000);
        if (rule.has("acceptedEventTypes")) {
            var values = rule.path("acceptedEventTypes");
            var types = new HashSet<String>();
            if (!values.isArray() || values.size() > 100) throw invalid("acceptedEventTypes");
            for (var item : values) {
                if (!item.isTextual() || item.asText().isEmpty() || item.asText().length() > 120 || !types.add(item.asText()))
                    throw invalid("acceptedEventTypes");
            }
        }
    }

    private static void decimal(JsonNode node, String field) {
        if (!node.path(field).isTextual() || !node.path(field).asText().matches("(0|[1-9][0-9]*)\\.[0-9]{2}"))
            throw invalid(field);
    }
}
