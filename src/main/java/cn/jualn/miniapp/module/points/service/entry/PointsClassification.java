package cn.jualn.miniapp.module.points.service.entry;

import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper.Fact;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class PointsClassification {
    private PointsClassification() {}

    static boolean visible(Fact fact, String reason) {
        return fact.classificationId() != null || "CLASSIFICATION_REQUIRED".equals(reason);
    }

    public static boolean hasVisible(List<Fact> facts, Function<String,JsonNode> policy) {
        var activities = effectiveActivities(facts);
        return facts.stream().anyMatch(fact -> fact.classificationId() != null
                || "EFFECTIVE".equals(fact.state()) && "PENDING".equals(resolution(policy, fact, activityGroup(activities, fact))));
    }

    static Map<ActivityKey,List<Fact>> effectiveActivities(List<Fact> facts) {
        return facts.stream().filter(fact -> fact.activityId() != null && "EFFECTIVE".equals(fact.state()))
                .collect(Collectors.groupingBy(PointsClassification::activityKey));
    }

    static List<Fact> activityGroup(Map<ActivityKey,List<Fact>> groups, Fact row) {
        return row.activityId() == null ? List.of() : groups.getOrDefault(activityKey(row), List.of());
    }

    private static ActivityKey activityKey(Fact fact) {
        return new ActivityKey(fact.personId(), fact.activityId(), fact.from(), fact.through());
    }

    record ActivityKey(String person, long activity, LocalDate from, LocalDate through) {}

    static String resolution(Function<String,JsonNode> policy, Fact row, List<Fact> others) {
        if (row.classifiedProject() != null)
            return row.classifiedProject().equals(row.project()) ? "INCLUDED" : "EXCLUDED";
        var competing = others.stream().filter(other -> "EFFECTIVE".equals(other.state()) && !other.project().equals(row.project())).toList();
        if (competing.isEmpty()) return "INCLUDED";
        boolean excluded = false;
        for (var other : competing) {
            if (!row.revisionId().equals(other.revisionId())) return "PENDING";
            var decisions = policy.apply(row.revisionId()).path("classificationRules");
            boolean resolved = false;
            for (var decision : decisions) {
                var first = decision.path("projects").path(0).asText();
                var second = decision.path("projects").path(1).asText();
                if (Set.of(first, second).equals(Set.of(row.project(), other.project()))) {
                    resolved = true;
                    excluded |= "PREFER_FIRST".equals(decision.path("resolution").asText()) && second.equals(row.project());
                    break;
                }
            }
            if (!resolved) return "PENDING";
        }
        return excluded ? "EXCLUDED" : "INCLUDED";
    }

}
