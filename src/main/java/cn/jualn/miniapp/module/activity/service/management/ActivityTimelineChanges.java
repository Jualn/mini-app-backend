package cn.jualn.miniapp.module.activity.service.management;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.service.ActionableTimelineChangeDetector.Change;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Activity-only transitions and snapshot labels. Public events compare confirmed values only. */
final class ActivityTimelineChanges {
    private ActivityTimelineChanges() { }

    static List<Change> timeChanges(List<TimelineFactBO> before, List<TimelineFactBO> after) {
        ArrayList<Change> result = new ArrayList<>();
        for (String semantic : List.of("REGISTRATION_START", "REGISTRATION_END", "ACTIVITY_START")) {
            List<TimelineFactBO> oldNodes = matches(before, semantic);
            List<TimelineFactBO> newNodes = matches(after, semantic);
            if (oldNodes.size() > 1 || newNodes.size() > 1) continue;
            TimelineFactBO oldNode = oldNodes.isEmpty() ? null : oldNodes.get(0);
            TimelineFactBO newNode = newNodes.isEmpty() ? null : newNodes.get(0);
            if (!confirmedState(oldNode, semantic) || !confirmedState(newNode, semantic)) continue;
            boolean main = "ACTIVITY_START".equals(semantic);
            String oldTime = scheduleValue(oldNode, main);
            String newTime = scheduleValue(newNode, main);
            boolean bothRanges = oldNode != null && newNode != null && oldNode.getEndTime() != null && newNode.getEndTime() != null;
            boolean sameStart = Objects.equals(anchorValue(oldNode), anchorValue(newNode));
            if (sameStart && !bothRanges || Objects.equals(oldTime, newTime)) continue;
            String label = switch (semantic) {
                case "REGISTRATION_START" -> "报名开始";
                case "REGISTRATION_END" -> "报名截止";
                default -> "活动开始";
            };
            result.add(new Change(label, oldTime == null ? "原待定" : oldTime,
                    newTime == null ? (newNode == null ? "已撤回" : "现待定")
                            : newTime));
        }
        return List.copyOf(result);
    }

    private static String anchorValue(TimelineFactBO node) {
        if (node == null || node.getStartTime() == null) return null;
        return Integer.valueOf(1).equals(node.getStartPrecision()) ? node.getStartTime().toLocalDate().toString()
                : PlatformTime.toApi(node.getStartTime()).toString();
    }

    private static String scheduleValue(TimelineFactBO node, boolean main) {
        String start = anchorValue(node);
        if (start == null || !main || node.getEndTime() == null) return start;
        return start + " / " + (Integer.valueOf(1).equals(node.getEndPrecision()) ? node.getEndTime().toLocalDate()
                : PlatformTime.toApi(node.getEndTime()));
    }

    static boolean locationChanged(String before, String after) {
        return !Objects.equals(locationValue(before), locationValue(after));
    }

    private static String locationValue(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static List<TimelineFactBO> matches(List<TimelineFactBO> nodes, String semantic) {
        return nodes == null ? List.of() : nodes.stream().filter(n -> semantic.equals(n.getNodeType())).toList();
    }

    private static boolean confirmedState(TimelineFactBO node, String semantic) {
        if (node == null) return true;
        if (Integer.valueOf(0).equals(node.getStartPrecision()))
            return node.getStartTime() == null && node.getEndTime() == null;
        if (!(Integer.valueOf(2).equals(node.getStartPrecision()) || "ACTIVITY_START".equals(semantic) && Integer.valueOf(1).equals(node.getStartPrecision())) || node.getStartTime() == null) return false;
        if (node.getEndTime() == null) return node.getEndPrecision() == null || Integer.valueOf(0).equals(node.getEndPrecision());
        return "ACTIVITY_START".equals(semantic) && node.getStartPrecision().equals(node.getEndPrecision())
                && !node.getEndTime().isBefore(node.getStartTime());
    }

    static List<Change> locationChanges(
            String before, String after, List<TimelineFactBO> previous,
            List<TimelineFactBO> current) {
        var changes = new ArrayList<Change>();
        var oldMain = uniqueMain(previous);
        var newMain = uniqueMain(current);
        addLocationChange(changes, "活动节点地点", oldMain == null ? null : oldMain.getLocation(), newMain == null ? null : newMain.getLocation());
        addLocationChange(changes, "活动地点", before, after);
        return List.copyOf(changes);
    }

    private static TimelineFactBO uniqueMain(List<TimelineFactBO> timeline) {
        var nodes = timeline.stream().filter(node -> "ACTIVITY_START".equals(node.getNodeType())).toList();
        return nodes.size() == 1 ? nodes.get(0) : null;
    }

    private static void addLocationChange(List<Change> changes, String label, String before, String after) {
        if (!locationChanged(before, after)) return;
        String oldValue = locationValue(before);
        String newValue = locationValue(after);
        changes.add(new Change(label, oldValue == null ? "原待定" : oldValue,
                newValue == null ? "已撤回" : newValue));
    }
}
