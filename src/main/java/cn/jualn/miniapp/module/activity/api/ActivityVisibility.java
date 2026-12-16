package cn.jualn.miniapp.module.activity.api;

import java.util.List;

/** Current audience facts for a read-side Activity visibility projection. */
public interface ActivityVisibility {
    ParticipationAudience audience(Long userId);

    boolean visible(long activityId, Long userId);

    /** In candidate order, one Activity and at most one fan-out page. Dependency failures propagate. */
    List<Long> visibleUsers(long activityId, List<Long> candidates);

    void requireVisible(long activityId, Long userId);
}
