package cn.jualn.miniapp.module.comment.api;

import cn.jualn.miniapp.common.enums.TargetType;
import java.util.Collection;
import java.util.Map;

public interface CommentStatisticsService {
    Map<Long, Long> visibleCounts(TargetType type, Collection<Long> targetIds);

    void setLikeCount(long commentId, long count);
}
