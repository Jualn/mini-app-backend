package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.common.time.PlatformTime;

import cn.jualn.miniapp.module.timeline.model.TimelineFact;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Compares only confirmed exact actionable semantics; ambiguous add/remove/precision changes stay silent. */
public final class ActionableTimelineChangeDetector {
    private ActionableTimelineChangeDetector() { }

    public record Change(String label, String before, String after) { }

    public static List<Change> timeChanges(List<TimelineFact> before, List<TimelineFact> after, Set<String> semantics) {
        java.util.ArrayList<Change> result = new java.util.ArrayList<>();
        for (String semantic : semantics.stream().sorted().toList()) {
            TimelineFact oldNode = uniqueExact(before, semantic);
            TimelineFact newNode = uniqueExact(after, semantic);
            if (oldNode != null && newNode != null && !Objects.equals(oldNode.getStartTime(), newNode.getStartTime())) {
                String label = newNode.getLabel() == null || newNode.getLabel().isBlank() ? semantic : newNode.getLabel();
                result.add(new Change(label, PlatformTime.toApi(oldNode.getStartTime()).toString(),
                        PlatformTime.toApi(newNode.getStartTime()).toString()));
            }
        }
        return List.copyOf(result);
    }

    public static List<Change> locationChanges(List<TimelineFact> before, List<TimelineFact> after, Set<String> semantics) {
        java.util.ArrayList<Change> result = new java.util.ArrayList<>();
        for (String semantic : semantics.stream().sorted().toList()) {
            TimelineFact oldNode = unique(before, semantic);
            TimelineFact newNode = unique(after, semantic);
            if (oldNode != null && newNode != null && effectiveValueChanged(oldNode.getLocation(), newNode.getLocation())) {
                String label = newNode.getLabel() == null || newNode.getLabel().isBlank() ? semantic : newNode.getLabel();
                result.add(new Change(label + "地点", oldNode.getLocation().trim(), newNode.getLocation().trim()));
            }
        }
        return List.copyOf(result);
    }

    public static boolean exactTimeChanged(List<TimelineFact> before, List<TimelineFact> after,
                                           Set<String> semantics) {
        for (String semantic : semantics) {
            TimelineFact oldNode = uniqueExact(before, semantic);
            TimelineFact newNode = uniqueExact(after, semantic);
            if (oldNode != null && newNode != null
                    && !Objects.equals(oldNode.getStartTime(), newNode.getStartTime())) return true;
        }
        return false;
    }

    public static boolean effectiveLocationChanged(List<TimelineFact> before, List<TimelineFact> after,
                                                   Set<String> semantics) {
        for (String semantic : semantics) {
            TimelineFact oldNode = unique(before, semantic);
            TimelineFact newNode = unique(after, semantic);
            if (oldNode != null && newNode != null && effective(oldNode.getLocation())
                    && effective(newNode.getLocation())
                    && !oldNode.getLocation().trim().equals(newNode.getLocation().trim())) return true;
        }
        return false;
    }

    public static boolean effectiveValueChanged(String before, String after) {
        return effective(before) && effective(after) && !before.trim().equals(after.trim());
    }

    private static TimelineFact uniqueExact(List<TimelineFact> nodes, String semantic) {
        TimelineFact node = unique(nodes, semantic);
        return node != null && Integer.valueOf(2).equals(node.getStartPrecision())
                && node.getStartTime() != null ? node : null;
    }

    private static TimelineFact unique(List<TimelineFact> nodes, String semantic) {
        List<TimelineFact> matches = nodes == null ? List.of() : nodes.stream()
                .filter(node -> semantic.equals(node.getNodeType())).toList();
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static boolean effective(String value) {
        return value != null && !value.isBlank();
    }
}
