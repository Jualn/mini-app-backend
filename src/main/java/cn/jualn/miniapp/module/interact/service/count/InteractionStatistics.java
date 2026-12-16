package cn.jualn.miniapp.module.interact.service.count;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.comment.api.CommentStatisticsService;
import cn.jualn.miniapp.module.interact.mapper.InteractionStatisticsMapper;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Article 读取和重建统计时的事实投影，不授予读取资格。
 * view_log 只用于文章，不能代替其他主体的浏览基准及未同步增量。
 */
@Service
@RequiredArgsConstructor
public class InteractionStatistics {
    private final InteractionStatisticsMapper mapper;
    private final CommentStatisticsService comments;

    public Map<Long, InteractionTotals> articleCounts(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        var commentCounts = comments.visibleCounts(TargetType.ARTICLE, ids);
        Map<Long, InteractionTotals> result = new HashMap<>();
        for (var row : mapper.counts(TargetType.ARTICLE.getCode(), ids)) {
            result.put(row.getTargetId(), new InteractionTotals(
                    row.getViewCount(), row.getLikeCount(),
                    commentCounts.getOrDefault(row.getTargetId(), 0L), row.getShareCount()));
        }
        return result;
    }
}
