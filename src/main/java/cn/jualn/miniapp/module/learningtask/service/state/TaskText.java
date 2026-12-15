package cn.jualn.miniapp.module.learningtask.service.state;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

/** Unicode length and whitespace rules shared by drafts, materials and reasons. */
public final class TaskText {
    private TaskText() {}

    public static void reason(String reason) {
        if (reason == null || blank(reason) || length(reason) > 1000) {
            throw invalid("reason");
        }
    }

    public static boolean blank(String value) {
        return trimmedLength(value) == 0;
    }

    public static int trimmedLength(String value) {
        int[] points = value.codePoints().toArray();
        int from = 0, to = points.length;
        while (from < to && space(points[from])) {
            from++;
        }
        while (to > from && space(points[to - 1])) {
            to--;
        }
        return to - from;
    }

    private static boolean space(int point) {
        return Character.isWhitespace(point) || Character.isSpaceChar(point) || point == 0xFEFF;
    }

    public static int length(String s) {
        return s.codePointCount(0, s.length());
    }
}
