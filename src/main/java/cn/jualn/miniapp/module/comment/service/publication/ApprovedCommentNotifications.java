package cn.jualn.miniapp.module.comment.service.publication;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.payload.data.CommentNoticeData;
import cn.jualn.miniapp.module.notify.payload.data.ReplyNoticeData;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class ApprovedCommentNotifications {
    private final CommentMapper commentMapper;
    private final NotifyService notifyService;
    private final PublicProfiles userService;
    private final InteractionSubjects subjects;
    private final CommunityCommentMapper community;

    void send(Comment comment, Comment parent, Long senderId, boolean formal) {
        if (parent != null) {
            sendReplyNotification(comment, parent, senderId);
        } else {
            sendTopLevelCommentNotification(comment, senderId, formal);
        }
    }

    private void sendTopLevelCommentNotification(Comment comment, Long senderId, boolean formal) {
        TargetType targetType = TargetType.fromCode(comment.getTargetType());
        ContentSummary content = getContentSummary(targetType, comment.getTargetId());

        if (content == null || content.getOwnerId() == null || content.getOwnerId().equals(senderId)) {
            return;
        }

        var actor = resolveActor(senderId);
        String senderName = actor == null ? "" : actor.nickname();

        NotifyPayload payload = NotifyPayload.builder()
                .receiverId(content.getOwnerId())
                .senderId(senderId)
                .type(targetType == TargetType.POST ? NotifyType.POST_COMMENTED : NotifyType.COMMENTED_ME)
                .mentorAnswer(formal)
                .title("有人评论了你")
                .content(truncate(comment.getContent(), 50))
                .targetType(targetType)
                .targetId(comment.getTargetId())
                .sourceKey("comment:" + comment.getId() + ":receiver:" + content.getOwnerId() + ":approved")
                .snapshot(commentSnapshot(comment, actor, content.getTitle(), false, content.getTitle(), null))
                .contentData(new CommentNoticeData(
                        comment.getTargetId(),
                        comment.getId(),
                        content.getTitle() == null ? "" : content.getTitle(),
                        truncate(comment.getContent(), 20),
                        senderName,
                        comment.getCreatedAt() == null ? LocalDateTime.now(TimeConfig.BUSINESS_ZONE) : comment.getCreatedAt(),
                        content.getPreview()))
                .build();

        notifyService.processNotificationPayload(payload);
    }

    private void sendReplyNotification(Comment comment, Comment parent, Long senderId) {
        var concreteTarget = community.get(comment.getReplyToCommentId()==null ? parent.getId() : comment.getReplyToCommentId());
        if(concreteTarget==null || concreteTarget.getStatus()!=1 || concreteTarget.getDeletedAt()!=null) return;
        Long receiverId = concreteTarget.getUserId();
        if (receiverId == null) return;
        if (receiverId.equals(senderId)) return;

        TargetType targetType = TargetType.fromCode(comment.getTargetType());
        var actor = resolveActor(senderId);
        String senderName = actor == null ? "" : actor.nickname();
        var subject = getContentSummary(targetType, comment.getTargetId());
        Comment quoted = parent;
        if (comment.getReplyToCommentId() != null) {
            var concrete = commentMapper.selectById(comment.getReplyToCommentId());
            if (concrete != null) quoted = concrete;
        }

        NotifyPayload payload = NotifyPayload.builder()
                .receiverId(receiverId)
                .senderId(senderId)
                .type(NotifyType.COMMENT_REPLIED)
                .title("有人回复了你")
                .content(truncate(comment.getContent(), 50))
                .targetType(targetType)
                .targetId(comment.getTargetId())
                .sourceKey("reply:" + comment.getId() + ":receiver:" + receiverId + ":approved")
                .snapshot(commentSnapshot(comment, actor, truncate(quoted.getContent(), 50), true,
                        subject == null ? null : subject.getTitle(), quoted.getContent() == null ? null : truncate(quoted.getContent(), 50)))
                .contentData(new ReplyNoticeData(
                        truncate(quoted.getContent(), 20),
                        truncate(comment.getContent(), 20),
                        senderName,
                        LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))
                .build();

        notifyService.processNotificationPayload(payload);
    }

    private NotificationContent.Snapshot commentSnapshot(
            Comment comment, NotificationContent.Actor actor, String context,
            boolean reply, String subjectTitle, String quote) {
        String resourceId = comment.getTargetId().toString();
        TargetType targetType = TargetType.fromCode(comment.getTargetType());
        NotificationContent.Target target = null;
        if (targetType == TargetType.POST) {
            target = NotificationContent.post(resourceId, comment.getId().toString());
        } else if (targetType == TargetType.ACTIVITY) {
            target = new NotificationContent.Target("ACTIVITY_DETAIL", null, null, resourceId, null);
        } else if (targetType == TargetType.EXAM) {
            target = new NotificationContent.Target("PUBLIC_EVENT_DETAIL", null, null, null, resourceId);
        }
        // Non-post replies have no newly promised semantic navigation in this Contract.
        if (reply && targetType != TargetType.POST) {
            target = null;
        }
        var subject = new NotificationContent.Subject(
                reply ? "COMMENT" : targetType == TargetType.EXAM ? "PUBLIC_EVENT" : targetType.name(),
                reply ? comment.getParentId().toString() : resourceId);
        return new NotificationContent.Snapshot(
                new NotificationContent.Presentation(
                        reply ? "有人回复了你" : "有人评论了你", truncate(comment.getContent(), 50), context, null, null, subjectTitle, quote),
                actor,
                subject, target);
    }

    private NotificationContent.Actor resolveActor(Long userId) {
        try {
            var user = userService.getSimpleInfo(userId);
            if (user == null || user.getNickname() == null || user.getNickname().isBlank()) return null;
            String avatar = user.getAvatarUrl();
            return new NotificationContent.Actor(userId.toString(), user.getNickname(),
                    avatar == null || avatar.isBlank() ? null : avatar);
        } catch (Exception e) {
            return null;
        }
    }

    private ContentSummary getContentSummary(TargetType type, Long targetId) {
        if (type == null || targetId == null) {
            return null;
        }

        if (type != TargetType.POST && type != TargetType.ACTIVITY && type != TargetType.EXAM) return null;
        var summary = subjects.require(type).notificationSummary(targetId);
        return summary == null ? null : ContentSummary.builder().ownerId(summary.ownerId()).title(summary.title()).preview(summary.preview()).build();
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        return s.codePointCount(0, s.length()) <= maxLen ? s : s.substring(0, s.offsetByCodePoints(0, maxLen)) + "...";
    }

    @Data
    @Builder
    private static class ContentSummary {
        private Long ownerId;
        private String title;
        private String preview;
    }
}
