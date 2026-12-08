package cn.jualn.miniapp.module.points.service.hours;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.*;

final class PointsPlanRules {
    private static final Set<String> HISTORY = Set.of("MEMBERSHIP_PERIOD_ONLY", "AUTHORIZED_PERSON_HISTORY");

    private PointsPlanRules() {}

    static void validate(JsonNode policy) {
        choice(policy, "historyVisibility", HISTORY);
        var rules = array(policy, "rules");
        if (rules.isEmpty() || rules.size() > 5) throw invalid("rules");

        var projects = new HashSet<String>();
        for (JsonNode rule : rules) {
            String project = text(rule, "project", 24);
            if (!projects.add(project)) throw invalid("rules");
            switch (project) {
                case "VOLUNTEERING", "DUTY_SERVICE" -> {
                    fields(rule, "project", "kind", "minutesPerPoint");
                    choice(rule, "kind", Set.of("AGGREGATE_MINUTES"));
                    minutes(rule, "minutesPerPoint");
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
                    minutes(rule, "thresholdMinutes");
                    minutes(rule, "minutesPerPoint");
                }
                case "COMPETITION" -> validateCompetition(rule);
                default -> throw invalid("project");
            }
        }

        var classifications = policy.path("classificationRules");
        if (!classifications.isArray() || classifications.size() > 10) throw invalid("classificationRules");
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
                "nationalAwardPoints", "acceptedEventTypes", "evidenceRequirements");
        choice(rule, "kind", Set.of("BEST_AWARD"));
        for (String field : Set.of("participationPoints", "schoolAwardPoints", "provincialAwardPoints", "nationalAwardPoints"))
            decimal(rule, field);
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
