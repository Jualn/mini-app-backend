package cn.jualn.miniapp.module.interact.service.view;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.interact.entity.ViewLog;
import cn.jualn.miniapp.module.interact.mapper.PostInteractionMapper;
import cn.jualn.miniapp.module.interact.mapper.ViewLogMapper;
import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import cn.jualn.miniapp.module.post.service.personal.SavedPosts;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 社区帖、文章分别按业务日去重；其余主体只积累待回写的浏览增量。 */
@Service
@RequiredArgsConstructor
public class InteractionViews {
    private final RedisService redisService;
    private final ArticleInteractions articleService;
    private final ViewLogMapper viewLogMapper;
    private final InteractionAccess access;
    private final SavedPosts community;
    private final PostInteractionMapper postFacts;

    @Transactional(rollbackFor = Exception.class,isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void view(TargetType targetType, Long targetId) {
        access.assertContentOnly(targetType);
        access.guardPublic(targetType, targetId, true);

        if (targetType == TargetType.POST && recordCommunityOpening(targetId)) return;
        if (targetType == TargetType.ARTICLE) {
            recordArticleView(targetId);
            return;
        }

        String deltaKey = RedisKeyConstant.viewDelta(targetType.getKey(), targetId);
        redisService.incrementAndRefresh(deltaKey, RedisKeyConstant.VIEW_DELTA_TTL);
        redisService.sAdd(RedisKeyConstant.VIEW_DIRTY_SET, deltaKey);
    }

    /** 最近浏览每次更新；只有当天首次打开才由 Post 递增计数。 */
    private boolean recordCommunityOpening(Long postId) {
        long actor = access.requireLogin();
        if (!community.recordOpening(actor, postId)) return false;
        var day = LocalDate.now(TimeConfig.BUSINESS_ZONE);
        if (!postFacts.viewed(actor, postId, day)) {
            postFacts.view(actor, postId, day);
            community.countOpening(postId);
        }
        return true;
    }

    private void recordArticleView(Long articleId) {
        long userId = access.requireLogin();
        try {
            viewLogMapper.insert(ViewLog.builder().userId(userId)
                    .targetType(TargetType.ARTICLE.getCode()).targetId(articleId)
                    .viewDay(LocalDate.now(TimeConfig.BUSINESS_ZONE)).build());
        } catch (DuplicateKeyException duplicate) {
            return;
        }
        articleService.rebuildStatistics(articleId);
    }
}
