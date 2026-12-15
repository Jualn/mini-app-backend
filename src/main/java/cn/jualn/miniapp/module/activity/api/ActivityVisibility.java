package cn.jualn.miniapp.module.activity.api;

import cn.jualn.miniapp.module.activity.model.ParticipationAudience;

/** Current audience facts for a read-side Activity visibility projection. */
public interface ActivityVisibility {
    ParticipationAudience audience(Long userId);

    boolean visible(long activityId, Long userId);

    void requireVisible(long activityId, Long userId);
}
