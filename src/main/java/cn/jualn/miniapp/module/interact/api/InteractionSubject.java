package cn.jualn.miniapp.module.interact.api;

import cn.jualn.miniapp.common.enums.TargetType;
import java.util.Collection;
import java.util.Map;

/** Subject-owned metadata and derived counter projection. Does not grant public access. */
public interface InteractionSubject {
    record Summary(Long ownerId, String title, String preview) {
        public Summary(Long ownerId, String title) { this(ownerId, title, null); }
    }
    TargetType targetType();
    Summary notificationSummary(long id);
    void commentApproved(long id);
    void setLikeCount(long id, long count);
    /** Update by primary key even when hidden; zero affected rows mean the target is absent. */
    int incrementViews(long id, long delta);
    Long viewCount(long id);
    Map<Long,Integer> viewCounts(Collection<Long> ids);
}
