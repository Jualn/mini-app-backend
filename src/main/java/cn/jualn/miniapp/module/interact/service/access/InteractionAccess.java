package cn.jualn.miniapp.module.interact.service.access;

import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;

/** Interact 内部访问检查，委托主体 owner 并复核 Article 的当前账号资格。 */
@Service
@RequiredArgsConstructor
public class InteractionAccess {
    private static final Set<TargetType> LIKE_ALLOWED_TYPES =
            Set.of(TargetType.POST, TargetType.ACTIVITY, TargetType.COMMENT, TargetType.EXAM, TargetType.ARTICLE);
    private static final Set<TargetType> CONTENT_ONLY_TYPES =
            Set.of(TargetType.POST, TargetType.ACTIVITY, TargetType.EXAM, TargetType.ARTICLE);
    private final UserAccountService userAccounts;
    private final CommentTargetAccess commentTargetAccess;

    public void guardPublic(TargetType type, Long id, boolean mutation) {
        if (type == TargetType.ARTICLE) requireLogin();
        if (type == TargetType.COMMENT) {
            if (commentTargetAccess.articleId(id) != null) requireLogin();
            commentTargetAccess.requirePublic(id, mutation);
        } else {
            commentTargetAccess.requireSubject(type, id, mutation);
        }
    }

    /**
     * 获取当前登录用户 ID，未登录抛出 UNAUTHORIZED。
     */
    public Long requireLogin() {
        Long userId = UserContext.getUserId();
        if (userId == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        // The legacy count route is anonymous, but Article counts require login.
        // Enforce current account eligibility here as well as in the HTTP guard.
        userAccounts.assertLoginAllowed(userId);
        return userId;
    }

    /**
     * 断言目标类型属于既有点赞允许集合。
     */
    public void assertLikeAllowed(TargetType targetType) {
        if (!supportsLike(targetType)) {
            throw ContractProblemException.badRequest("该目标类型不支持点赞");
        }
    }

    /**
     * 断言目标类型为内容型（POST / ACTIVITY / EXAM / ARTICLE），COMMENT 不支持分享和浏览。
     */
    public void assertContentOnly(TargetType targetType) {
        if (!CONTENT_ONLY_TYPES.contains(targetType)) {
            throw ContractProblemException.badRequest("该目标类型不支持此操作");
        }
    }

    /**
     * 区分社区帖（含导师答疑）及其评论。保留成长记录的即时复核；
     * 此结果用于选择数据源和取消策略，不能替代公开资格检查。
     */
    public boolean isCommunityTarget(TargetType type, long id) {
        commentTargetAccess.requireGrowthIfAny(type, id);
        return (type == TargetType.POST && commentTargetAccess.isNormalPost(id))
                || (type == TargetType.COMMENT && commentTargetAccess.isNormalPostComment(id));
    }

    public void guardUnlike(TargetType type, long id) {
        // 社区主体失效后仍允许移除本人关系，其他主体先按写操作复核。
        if (!isCommunityTarget(type, id)) guardPublic(type, id, true);
    }

    public boolean supportsLike(TargetType type) {
        return LIKE_ALLOWED_TYPES.contains(type);
    }
}
