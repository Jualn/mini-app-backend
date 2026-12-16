package cn.jualn.miniapp.module.interact.service.like;

import cn.jualn.miniapp.module.post.model.PostType;

import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.comment.service.article.ArticleCommentNotifications;
import cn.jualn.miniapp.module.comment.api.CommentNotificationFactsService;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.post.api.PostNotificationFactsService;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Interact 内部点赞通知快照与稳定 sourceKey；仅由实际新增点赞触发。 */
@Service
@RequiredArgsConstructor
public class LikeNotifications {
    private final PostNotificationFactsService postNotificationFacts;
    private final CommentNotificationFactsService commentNotificationFacts;
    private final PublicProfiles userService;
    private final NotifyService notifyService;
    private final ArticleInteractions articleService;
    private final CommentTargetAccess commentTargetAccess;
    private final ArticleCommentNotifications articleCommentNotifications;
    private final cn.jualn.miniapp.module.post.service.access.PostPublicAccess postAccess;

    void notifyLike(Long actorId, TargetType targetType, Long targetId) {
        Long recipient = null;
        String context = null;
        NotificationContent.Target target = null;
        String subjectTitle = null;
        String quote = null;
        NotifyType type;
        if (targetType == TargetType.POST) {
            var fact = postNotificationFacts.published(targetId);
            if (fact == null) {
                return;
            }
            if (PostType.isCommunityCode(postAccess.require(targetId,false).postType())) return;
            recipient = fact.ownerId();
            context = fact.title();
            subjectTitle = fact.title();
            quote = fact.preview();
            type = NotifyType.POST_LIKED;
            target = new NotificationContent.Target("POST_DETAIL", targetId.toString(), null, null, null);
        } else if (targetType == TargetType.COMMENT) {
            var fact = commentNotificationFacts.published(targetId);
            if (fact == null) {
                return;
            }
            if(fact.targetType()==TargetType.POST.getCode() && PostType.isCommunityCode(postAccess.require(fact.targetId(),false).postType())) return;
            recipient = fact.ownerId();
            context = fact.preview();
            quote = fact.preview();
            type = NotifyType.COMMENT_LIKED;
            if (fact.targetType() == TargetType.POST.getCode()) {
                var post = postNotificationFacts.published(fact.targetId());
                subjectTitle = post == null ? null : post.title();
                target = new NotificationContent.Target("POST_DETAIL", String.valueOf(fact.targetId()), targetId.toString(), null, null);
            }
            if (fact.targetType() == TargetType.ARTICLE.getCode()) {
                subjectTitle = articleService.publicTitle(fact.targetId());
                target = articleCommentNotifications.target(fact.targetId(), targetId);
            }
        } else {
            return;
        }
        if (recipient.equals(actorId)) {
            return;
        }
        var actor = userService.getSimpleInfo(actorId);
        var actorSnapshot = actor == null || actor.getNickname() == null || actor.getNickname().isBlank() ? null
                : new NotificationContent.Actor(actorId.toString(), actor.getNickname(),
                actor.getAvatarUrl() == null || actor.getAvatarUrl().isBlank() ? null : actor.getAvatarUrl());
        String title = targetType == TargetType.POST ? "有人赞了你的帖子" : "有人赞了你的评论";
        var snapshot = new NotificationContent.Snapshot(
                new NotificationContent.Presentation(title, null, context, null, null, subjectTitle, quote),
                actorSnapshot, new NotificationContent.Subject(targetType.name(), targetId.toString()), target);
        Long articleId = targetType == TargetType.COMMENT ? commentTargetAccess.articleId(targetId) : null;
        TargetType notificationTarget = articleId == null ? targetType : target == null ? null : TargetType.ARTICLE;
        Long notificationTargetId = articleId == null ? targetId : target == null ? null : articleId;
        // First positive fact per actor/subject; unlike/re-like does not promise another notification.
        notifyService.processNotificationPayload(cn.jualn.miniapp.module.notify.payload.NotifyPayload.builder()
                .receiverId(recipient).senderId(actorId).type(type).title(title).content(context == null ? "" : context)
                .targetType(notificationTarget).targetId(notificationTargetId).snapshot(snapshot)
                .sourceKey("like:" + targetType.name() + ":" + targetId + ":actor:" + actorId + ":recipient:" + recipient).build());
    }
}
