package cn.jualn.miniapp.module.interact.service.count;

import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import cn.jualn.miniapp.module.interact.service.access.InteractionAccess.LikePage;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.interact.mapper.LikeCountRow;
import cn.jualn.miniapp.module.interact.entity.LikeRecord;
import cn.jualn.miniapp.module.interact.entity.ShareRecord;
import cn.jualn.miniapp.module.interact.mapper.LikeRecordMapper;
import cn.jualn.miniapp.module.interact.mapper.ShareRecordMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/** 点赞按关系事实聚合；普通浏览使用主体基准值加 Redis 未同步增量。 */
@Service
@RequiredArgsConstructor
public class InteractionCounts {
    private final LikeRecordMapper likeRecordMapper;
    private final ShareRecordMapper shareRecordMapper;
    private final RedisService redisService;
    private final InteractionSubjects subjects;
    private final ArticleInteractions articleService;
    private final InteractionAccess access;

    /** 关系是唯一事实，不让旧缓存、迟到回填或计数器缺失改变结果。 */
    public long getLikeCount(TargetType targetType, Long targetId) {
        access.guardPublic(targetType, targetId, false);
        return countLikeFromDB(targetType.getCode(), targetId);
    }

    public record PageLikes(Map<Long, Integer> counts, Map<Long, Boolean> liked) {}
    public record ContentPage(PageLikes likes, Map<Long, Integer> views) {}

    /** 本人点赞及总数共用同一次完整核验。调用方不能提供账号、可见性标识或历史凭据。 */
    public PageLikes pageLikes(TargetType type, Collection<Long> ids) {
        return likes(access.requireLikePage(type, ids));
    }

    public ContentPage contentPage(TargetType type, Collection<Long> ids) {
        access.assertContentOnly(type);
        var page = access.requireLikePage(type, ids);
        return new ContentPage(likes(page), views(page));
    }

    /** Personal posts may be private. The Post owner selects authorized rows before projection. */
    public PageLikes personalPostLikes(List<Long> ids) {
        long actor = access.requireLogin();
        access.assertLikeAllowed(TargetType.POST);
        return likes(new LikePage(actor, TargetType.POST, ids, true));
    }

    private PageLikes likes(LikePage page) {
        if (page.ids().isEmpty()) return new PageLikes(Map.of(), Map.of());
        int type = page.type().getCode();
        Set<Long> mine = likeRecordMapper.selectLikedTargetIds(page.actor(), type, page.ids());
        Map<Long, Boolean> liked = new HashMap<>();
        Map<Long, Integer> counts = new HashMap<>();
        for (Long id : page.ids()) {
            liked.put(id, mine.contains(id));
            counts.put(id, 0);
        }
        for (LikeCountRow row : likeRecordMapper.selectLikeCountBatch(type, page.ids())) {
            counts.replace(row.getTargetId(), row.getCount());
        }
        return new PageLikes(counts, liked);
    }

    public long getShareCount(TargetType targetType, Long targetId) {
        access.guardPublic(targetType, targetId, false);
        access.assertContentOnly(targetType);

        Long count = shareRecordMapper.selectCount(new LambdaQueryWrapper<ShareRecord>()
                .eq(ShareRecord::getTargetType, targetType.getCode())
                .eq(ShareRecord::getTargetId, targetId));
        return count == null ? 0L : count;
    }

    /**
     * 查询目标浏览总数。
     *
     * <p>读路径：
     * <pre>
     *   内容表 view_count + Redis view_delta
     * </pre>
     *
     * <p>DB 是长期基准，Redis 只保存尚未刷库的短期增量。
     *
     * @param targetType 目标类型（POST / ACTIVITY / EXAM，不支持 COMMENT）
     * @param targetId   目标 ID
     * @return 浏览量
     */
    public long getViewCount(TargetType targetType, Long targetId) {
        access.guardPublic(targetType, targetId, false);
        if (targetType == TargetType.ARTICLE) return articleService.statistics(targetId).viewCount();
        access.assertContentOnly(targetType);

        long dbCount = loadViewCountFromContentTable(targetType, targetId);

        if (targetType == TargetType.POST && access.isCommunityTarget(targetType, targetId)) return dbCount;
        String deltaKey = RedisKeyConstant.viewDelta(targetType.getKey(), targetId);
        Long delta = redisService.getLong(deltaKey);

        return dbCount + (delta == null ? 0L : Math.max(0L, delta));
    }

    /** 社区帖的浏览按业务日直接入库；其余主体保留原有的统计来源。 */
    private Map<Long, Integer> views(LikePage page) {
        List<Long> distinctIds = page.ids();
        if (distinctIds.isEmpty()) return Map.of();
        TargetType targetType = page.type();
        if (targetType == TargetType.ARTICLE) {
            Map<Long, Integer> result = new HashMap<>();
            distinctIds.forEach(id -> result.put(id, safeLongToInt(articleService.statistics(id).viewCount())));
            return result;
        }

        // 1. DB 基准值：内容表 view_count
        Map<Long, Integer> dbCounts = batchLoadViewCountFromContentTable(targetType, distinctIds);

        if (page.communityPosts()) {
            return dbCounts;
        }
        // 2. Redis 未同步增量：view_delta
        List<String> deltaKeys = distinctIds.stream()
                .map(id -> RedisKeyConstant.viewDelta(targetType.getKey(), id))
                .toList();

        Map<String, Long> deltaValues = redisService.multiGetLong(deltaKeys);

        // 3. 合并 DB + Redis delta
        Map<Long, Integer> result = new HashMap<>(distinctIds.size());
        for (int i = 0; i < distinctIds.size(); i++) {
            Long targetId = distinctIds.get(i);

            long dbCount = dbCounts.getOrDefault(targetId, 0);
            Long delta = deltaValues.get(deltaKeys.get(i));
            long total = dbCount + (delta == null ? 0L : Math.max(0L, delta));

            result.put(targetId, safeLongToInt(total));
        }

        return result;
    }

    private long countLikeFromDB(Integer targetTypeCode, Long targetId) {
        Long count = likeRecordMapper.selectCount(new LambdaQueryWrapper<LikeRecord>()
                .eq(LikeRecord::getTargetType, targetTypeCode)
                .eq(LikeRecord::getTargetId, targetId));
        return count == null ? 0L : count;
    }

    /**
     * 从内容表读取浏览量基准值。
     *
     * <p>注意：不再 count view_log。
     * 此处不包括单独按 view_log 统计的 Article。</p>
     */
    private long loadViewCountFromContentTable(TargetType targetType, Long targetId) {
        Long count = hasSubjectCounter(targetType)
                ? subjects.require(targetType).viewCount(targetId) : 0L;

        return count == null ? 0L : Math.max(0L, count);
    }

    private static boolean hasSubjectCounter(TargetType type) {
        return type == TargetType.POST || type == TargetType.ACTIVITY || type == TargetType.EXAM;
    }

    private int safeLongToInt(long value) {
        if (value <= 0L) {
            return 0;
        }
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) value;
    }

    private Map<Long, Integer> batchLoadViewCountFromContentTable(TargetType targetType, List<Long> targetIds) {
        if (targetIds == null || targetIds.isEmpty()) {
            return Map.of();
        }

        return hasSubjectCounter(targetType)
                ? subjects.require(targetType).viewCounts(targetIds) : Map.of();
    }
}
