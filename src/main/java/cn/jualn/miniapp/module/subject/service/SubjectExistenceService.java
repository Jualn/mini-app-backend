package cn.jualn.miniapp.module.subject.service;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.article.service.read.ArticleVisibility;
import cn.jualn.miniapp.module.comment.service.access.CommentSubjectVisibility;
import cn.jualn.miniapp.module.subject.mapper.SubjectExistenceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 兼容存在性投影，不授予访问或操作权限。资格、锁和相关缓存失效仍由主体所有者负责。
 * Article 及其评论直接查询所有者；其他受支持的投影允许短期缓存。
 */
@Component
@RequiredArgsConstructor
public class SubjectExistenceService {
    private static final Duration NOT_EXISTS_TTL = Duration.ofSeconds(30);

    private final RedisService redisService;
    private final SubjectExistenceMapper subjects;
    private final CommentSubjectVisibility comments;
    private final ArticleVisibility articleVisibility;

    public void assertArticleComment(long id) {
        if (!comments.articleCommentVisible(id)) throw ContractProblemException.notFound("Comment is unavailable");
    }

    public void assertExists(TargetType targetType, Long targetId) {
        if (!exists(targetType, targetId)) {
            throw ContractProblemException.notFound(targetType.getDesc() + "不存在");
        }
    }

    public boolean exists(TargetType targetType, Long targetId) {
        if (targetType == TargetType.ARTICLE) return articleVisibility.exists(targetId);
        if (targetType == TargetType.COMMENT) {
            Boolean visible = comments.articleVisibility(targetId);
            if (visible != null) return visible;
        }

        int projectionType = requireProjectionCode(targetType);
        String key = RedisKeyConstant.targetExists(targetType.getKey(), targetId);
        String cached = redisService.getString(key);
        if ("1".equals(cached)) return true;
        if (redisService.isNullPlaceholder(cached)) return false;

        boolean exists = subjects.exists(projectionType, targetId);
        cacheResult(key, exists);
        return exists;
    }

    public void assertAllExist(TargetType targetType, List<Long> targetIds) {
        if (CollectionUtils.isEmpty(targetIds)) return;

        List<Long> notFoundIds = resolveNotExistIds(targetType, targetIds);
        if (!notFoundIds.isEmpty()) {
            throw ContractProblemException.notFound(targetType.getDesc() + "不存在，id=" + notFoundIds);
        }
    }

    private List<Long> resolveNotExistIds(TargetType targetType, List<Long> targetIds) {
        if (targetType == TargetType.ARTICLE || targetType == TargetType.COMMENT) {
            return targetIds.stream().filter(id -> !exists(targetType, id)).toList();
        }

        int projectionType = requireProjectionCode(targetType);
        List<String> keys = targetIds.stream()
                .map(id -> RedisKeyConstant.targetExists(targetType.getKey(), id))
                .toList();
        Map<String, String> cachedValues = redisService.multiGet(keys, String.class);
        List<Long> cacheMissIds = new ArrayList<>();
        List<Long> confirmedMissIds = new ArrayList<>();
        for (int i = 0; i < targetIds.size(); i++) {
            String cached = cachedValues.get(keys.get(i));
            if ("1".equals(cached)) continue;
            if (redisService.isNullPlaceholder(cached)) {
                confirmedMissIds.add(targetIds.get(i));
            } else {
                cacheMissIds.add(targetIds.get(i));
            }
        }

        // 保持原短路和报错顺序：已有确定缺失项时，不再回源其余未命中项。
        if (!confirmedMissIds.isEmpty()) return confirmedMissIds;
        if (cacheMissIds.isEmpty()) return List.of();

        Set<Long> existing = subjects.existingIds(projectionType, cacheMissIds);
        for (Long id : cacheMissIds) {
            boolean found = existing.contains(id);
            cacheResult(RedisKeyConstant.targetExists(targetType.getKey(), id), found);
            if (!found) confirmedMissIds.add(id);
        }
        return confirmedMissIds;
    }

    private void cacheResult(String key, boolean exists) {
        if (exists) {
            redisService.set(key, "1", RedisKeyConstant.TARGET_EXIST_TTL);
        } else {
            redisService.setNullPlaceholder(key, NOT_EXISTS_TTL);
        }
    }

    /** 与 SubjectExistenceMapper 的只读投影一致；旧缓存值不能使未支持类型变得可用。 */
    private static int requireProjectionCode(TargetType type) {
        return switch (type) {
            case POST, ACTIVITY, EXAM, COMMENT, NOTIFICATION -> type.getCode();
            default -> throw ContractProblemException.badRequest("Unsupported target type: " + type);
        };
    }
}
