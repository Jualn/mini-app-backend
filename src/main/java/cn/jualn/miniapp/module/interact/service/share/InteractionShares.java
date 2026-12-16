package cn.jualn.miniapp.module.interact.service.share;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.interact.entity.ShareRecord;
import cn.jualn.miniapp.module.interact.mapper.PostInteractionMapper;
import cn.jualn.miniapp.module.interact.mapper.ShareRecordMapper;
import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import cn.jualn.miniapp.module.post.PostProblems;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 可观测分享事件先去重，再与普通分享记录在同一事务内提交。 */
@Service
@RequiredArgsConstructor
public class InteractionShares {
    private final ShareRecordMapper shareRecordMapper;
    private final ArticleInteractions articleService;
    private final InteractionAccess access;
    private final PostInteractionMapper postFacts;

    @Transactional(rollbackFor=Exception.class,isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void share(TargetType type, Long id, Integer platform, String action, String eventId) {
        if (action == null && eventId == null) {
            share(type, id, platform);
            return;
        }
        if (type != TargetType.POST || action == null || eventId == null || eventId.isBlank() || eventId.length() > 128
                || !Set.of("WECHAT_SHARE_INVOKED", "POSTER_SAVED").contains(action)
                || ("WECHAT_SHARE_INVOKED".equals(action) && (platform == null || (platform != 1 && platform != 2)))) {
            throw PostProblems.invalid("action", "INVALID_VALUE", "Invalid observable share event");
        }
        long actor = access.requireLogin();
        access.guardPublic(type, id, true);
        if (!access.isCommunityTarget(type, id)) {
            throw PostProblems.invalid("action", "INVALID_VALUE", "Observable events require a NORMAL post");
        }
        if (recordEvent(actor, eventId, id, action, platform)) {
            // 仅新事件进入普通分享写路径，保留原有账号及主体的再次复核。
            share(type, id, platform);
        }
    }

    private boolean recordEvent(long actor, String eventId, Long postId, String action, Integer platform) {
        var previous = postFacts.share(actor, eventId);
        if (previous != null) {
            requireSameEvent(previous, postId, action, platform);
            return false;
        }
        try {
            postFacts.shareEvent(actor, eventId, postId, action, platform);
            return true;
        } catch (DuplicateKeyException duplicate) {
            requireSameEvent(postFacts.share(actor, eventId), postId, action, platform);
            return false;
        }
    }

    private static void requireSameEvent(PostInteractionMapper.Share saved, Long postId, String action, Integer platform) {
        if (saved == null || !Objects.equals(saved.postId(), postId)
                || !action.equals(saved.action()) || !Objects.equals(platform, saved.platform())) {
            throw ContractProblemException.conflict("idempotency-key-reused", "Share event already used");
        }
    }

    /** 无事件标识的分享逐次记账；Article 同事务重建自身统计。 */
    @Transactional(rollbackFor = Exception.class,isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void share(TargetType targetType, Long targetId, Integer platform) {
        Long userId = access.requireLogin();
        access.assertContentOnly(targetType);
        access.guardPublic(targetType, targetId, true);

        shareRecordMapper.insert(ShareRecord.builder()
                .userId(userId)
                .targetType(targetType.getCode())
                .targetId(targetId)
                .platform(platform)
                .build());
        if (targetType == TargetType.ARTICLE) articleService.rebuildStatistics(targetId);
    }
}
