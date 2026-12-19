package cn.jualn.miniapp.module.timeline.service;

import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Selects the canonical read-only card projection from an owning resource's timeline. */
public final class CardTimelinePolicy {
    private static final Comparator<TimelineFact> DISPLAY_ORDER = Comparator
            .comparingInt(CardTimelinePolicy::displayOrder)
            .thenComparing(CardTimelinePolicy::nodeKey);

    private CardTimelinePolicy() {
    }

    public static TimelineFact select(List<TimelineFact> timeline, LocalDateTime now) {
        Objects.requireNonNull(now, "selection time");
        List<TimelineFact> nodes = timeline == null ? List.of() : timeline;

        TimelineFact current = nodes.stream()
                .filter(node -> current(node, now))
                .min(DISPLAY_ORDER)
                .orElse(null);
        if (current != null) {
            return current;
        }

        LocalDate today = now.toLocalDate();
        TimelineFact future = nodes.stream()
                .filter(node -> future(node, now, today))
                .min(Comparator.comparing(CardTimelinePolicy::startDate)
                        .thenComparingInt(CardTimelinePolicy::precisionOrder)
                        .thenComparing(CardTimelinePolicy::exactStart,
                                Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(DISPLAY_ORDER))
                .orElse(null);
        if (future != null) {
            return future;
        }

        return nodes.stream()
                .filter(CardTimelinePolicy::text)
                .min(DISPLAY_ORDER)
                .orElse(null);
    }

    private static boolean current(TimelineFact node, LocalDateTime now) {
        if (exact(node)) {
            LocalDateTime start = node.getStartTime();
            LocalDateTime end = node.getEndTime();
            if (end != null && end.isAfter(start)) {
                return !now.isBefore(start) && now.isBefore(end);
            }
            return now.equals(start);
        }
        if (date(node)) {
            LocalDate today = now.toLocalDate();
            LocalDate start = node.getStartTime().toLocalDate();
            LocalDate end = node.getEndTime() == null ? start : node.getEndTime().toLocalDate();
            return !today.isBefore(start) && !today.isAfter(end);
        }
        return false;
    }

    private static boolean future(TimelineFact node, LocalDateTime now, LocalDate today) {
        return exact(node) && node.getStartTime().isAfter(now)
                || date(node) && node.getStartTime().toLocalDate().isAfter(today);
    }

    private static boolean exact(TimelineFact node) {
        return node != null && Integer.valueOf(2).equals(node.getStartPrecision())
                && node.getStartTime() != null;
    }

    private static boolean date(TimelineFact node) {
        return node != null && Integer.valueOf(1).equals(node.getStartPrecision())
                && node.getStartTime() != null;
    }

    private static boolean text(TimelineFact node) {
        return node != null && Integer.valueOf(0).equals(node.getStartPrecision())
                && node.getTimeDescription() != null && !node.getTimeDescription().isBlank();
    }

    private static LocalDate startDate(TimelineFact node) {
        return node.getStartTime().toLocalDate();
    }

    private static int precisionOrder(TimelineFact node) {
        return date(node) ? 0 : 1;
    }

    private static LocalDateTime exactStart(TimelineFact node) {
        return exact(node) ? node.getStartTime() : null;
    }

    private static int displayOrder(TimelineFact node) {
        return node.getSortOrder() == null ? 0 : node.getSortOrder();
    }

    private static String nodeKey(TimelineFact node) {
        return node.getNodeKey() == null ? "" : node.getNodeKey();
    }
}
