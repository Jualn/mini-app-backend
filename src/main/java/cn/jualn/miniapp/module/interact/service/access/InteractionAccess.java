package cn.jualn.miniapp.module.interact.service.access;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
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
    private final PostPublicAccess posts;
    private final ActivityPublicAccess activities;
    private final PublicEventPublicAccess events;
    private final ArticleInteractions articles;
    private final CommentTargetAccess comments;

    public void guardPublic(TargetType type, Long id, boolean mutation) {
        if (type == TargetType.ARTICLE) requireLogin();
        if (type == null || id == null) throw ContractProblemException.badRequest("请求参数错误");
        switch (type) {
            case POST -> posts.require(id, mutation);
            case ACTIVITY -> activities.require(id, mutation);
            case EXAM -> events.require(id, mutation);
            case ARTICLE -> {
                if (mutation) articles.lockInteraction(id, false);
                else articles.assertPublic(id);
            }
            case COMMENT -> {
                if (comments.articleId(id) != null) requireLogin();
                comments.requirePublic(id, mutation);
            }
            default -> throw ContractProblemException.badRequest("无效的目标类型");
        }
    }

    /** 仅供本次列表组装；不向调用模块接收资格、用户或帖子类型。 */
    public record LikePage(long actor, TargetType type, List<Long> ids, boolean communityPosts) {}

    public LikePage requireLikePage(TargetType type, Collection<Long> targets) {
        long actor = requireLogin();
        assertLikeAllowed(type);
        List<Long> ids = targets.stream().distinct().toList();
        boolean communityPosts = false;
        if (!ids.isEmpty()) {
            if (ids.stream().anyMatch(Objects::isNull)) throw ContractProblemException.badRequest("请求参数错误");
            switch (type) {
                case POST -> {
                    var page = posts.interactionPage(ids);
                    page.requireAll(ids);
                    communityPosts = page.allCommunity();
                }
                case COMMENT -> comments.requirePublicPage(ids);
                // 本人点赞关系已校验当前账号；文章仍逐项应用展示场景和署名资格。
                case ARTICLE -> ids.forEach(articles::assertPublic);
                default -> ids.forEach(id -> guardPublic(type, id, false));
            }
        }
        return new LikePage(actor, type, ids, communityPosts);
    }

    /** 历史关系不随主体失效删除，按本次访问资格筛选后再补页。 */
    public Set<Long> visiblePostHistory(List<Long> ids) {
        if (ids.stream().anyMatch(Objects::isNull)) throw ContractProblemException.badRequest("请求参数错误");
        return posts.interactionPage(ids).visibleIds();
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
        return (type == TargetType.POST && posts.isCommunityInteraction(id))
                || (type == TargetType.COMMENT && comments.isCommunityInteraction(id));
    }

    public void guardUnlike(TargetType type, long id) {
        // 社区主体失效后仍允许移除本人关系，其他主体先按写操作复核。
        if (!isCommunityTarget(type, id)) guardPublic(type, id, true);
    }

    public boolean supportsLike(TargetType type) {
        return LIKE_ALLOWED_TYPES.contains(type);
    }
}
