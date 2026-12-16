package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.common.time.PlatformTime;

import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Compares only confirmed exact actionable semantics; ambiguous add/remove/precision changes stay silent. */
public final class ActionableTimelineChangeDetector {
    private ActionableTimelineChangeDetector() { }

    public record Change(String label, String before, String after) { }

    public static List<Change> timeChanges(List<TimelineFactBO> before, List<TimelineFactBO> after, Set<String> semantics) {
        java.util.ArrayList<Change> result = new java.util.ArrayList<>();
        for (String semantic : semantics.stream().sorted().toList()) {
            TimelineFactBO oldNode = uniqueExact(before, semantic);
            TimelineFactBO newNode = uniqueExact(after, semantic);
            if (oldNode != null && newNode != null && !Objects.equals(oldNode.getStartTime(), newNode.getStartTime())) {
                String label = newNode.getLabel() == null || newNode.getLabel().isBlank() ? semantic : newNode.getLabel();
                result.add(new Change(label, PlatformTime.toApi(oldNode.getStartTime()).toString(),
                        PlatformTime.toApi(newNode.getStartTime()).toString()));
            }
        }
        return List.copyOf(result);
    }

    public static List<Change> locationChanges(List<TimelineFactBO> before, List<TimelineFactBO> after, Set<String> semantics) {
        java.util.ArrayList<Change> result = new java.util.ArrayList<>();
        for (String semantic : semantics.stream().sorted().toList()) {
            TimelineFactBO oldNode = unique(before, semantic);
            TimelineFactBO newNode = unique(after, semantic);
            if (oldNode != null && newNode != null && effectiveValueChanged(oldNode.getLocation(), newNode.getLocation())) {
                String label = newNode.getLabel() == null || newNode.getLabel().isBlank() ? semantic : newNode.getLabel();
                result.add(new Change(label + "地点", oldNode.getLocation().trim(), newNode.getLocation().trim()));
            }
        }
        return List.copyOf(result);
    }

    public static boolean exactTimeChanged(List<TimelineFactBO> before, List<TimelineFactBO> after,
                                           Set<String> semantics) {
        for (String semantic : semantics) {
            TimelineFactBO oldNode = uniqueExact(before, semantic);
            TimelineFactBO newNode = uniqueExact(after, semantic);
            if (oldNode != null && newNode != null
                    && !Objects.equals(oldNode.getStartTime(), newNode.getStartTime())) return true;
        }
        return false;
    }

    public static boolean effectiveLocationChanged(List<TimelineFactBO> before, List<TimelineFactBO> after,
                                                   Set<String> semantics) {
        for (String semantic : semantics) {
            TimelineFactBO oldNode = unique(before, semantic);
            TimelineFactBO newNode = unique(after, semantic);
            if (oldNode != null && newNode != null && effective(oldNode.getLocation())
                    && effective(newNode.getLocation())
                    && !oldNode.getLocation().trim().equals(newNode.getLocation().trim())) return true;
        }
        return false;
    }

    public static boolean effectiveValueChanged(String before, String after) {
        return effective(before) && effective(after) && !before.trim().equals(after.trim());
    }

    private static TimelineFactBO uniqueExact(List<TimelineFactBO> nodes, String semantic) {
        TimelineFactBO node = unique(nodes, semantic);
        return node != null && Integer.valueOf(2).equals(node.getStartPrecision())
                && node.getStartTime() != null ? node : null;
    }

    private static TimelineFactBO unique(List<TimelineFactBO> nodes, String semantic) {
        List<TimelineFactBO> matches = nodes == null ? List.of() : nodes.stream()
                .filter(node -> semantic.equals(node.getNodeType())).toList();
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static boolean effective(String value) {
        return value != null && !value.isBlank();
    }
}
