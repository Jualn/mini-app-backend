package cn.jualn.miniapp.module.comment.service.publication;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.audit.api.AuditTarget;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.history.AutomaticAuditHistory;
import cn.jualn.miniapp.module.audit.api.AuditResultCallback;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.model.CommentStatus;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@AuditTarget(AuditScene.COMMENT)
public class CommentAuditCallback implements AuditResultCallback {

    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers> mentorAnswers;
    private final CommentMapper commentMapper;
    private final AutomaticAuditHistory auditLogs;
    private final NotifyService notifyService;
    private final PublicProfiles userService;
    private final InteractionSubjects subjects;
    private final cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess targetAccess;
    private final cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper community;

    @Override
    public void onPass(Long commentId, Long auditLogId) {
        if (!auditLogs.allPassed(AuditScene.COMMENT, commentId)) return;

        activateCommentAfterAuditPass(commentId);
    }

    @Override
    public void onReject(Long commentId, Long auditLogId, String reason) {
        int rows = commentMapper.update(
                new LambdaUpdateWrapper<Comment>()
                        .set(Comment::getAuditStatus, AuditStatus.PENDING.getCode())
                        .set(Comment::getStatus, CommentStatus.PENDING.getCode())
                        .eq(Comment::getId, commentId)
                        .eq(Comment::getStatus, CommentStatus.PENDING.getCode())
        );

        if (rows <= 0) {
            return;
        }

        log.info("[CommentAudit] 机器风险内容已转人工复核，commentId={}", commentId);
    }

    public void activateCommentAfterAuditPass(Long commentId) {
        if (commentId == null) {
            return;
        }

        Comment comment = commentMapper.selectById(commentId);
        if (comment == null) {
            return;
        }

        if(targetAccess.isQaPostComment(commentId) && comment.getParentId()==null)mentorAnswers.getObject().guardPublication(commentId);
        targetAccess.lockForRemoval(commentId);
        comment = commentMapper.selectById(commentId);
        if(comment==null || comment.getStatus()!=0 || comment.getAuditStatus()!=0)return;
        targetAccess.requireSubject(TargetType.fromCode(comment.getTargetType()),comment.getTargetId(),true);
        if(comment.getParentId()!=null) {
            var root=community.get(comment.getParentId());
            if(root==null || (root.getStatus()!=1 && !(Boolean.TRUE.equals(comment.getCommunityThread()) && java.util.Set.of(3,4).contains(root.getStatus())))) return;
        }
        boolean formal=targetAccess.isQaPostComment(commentId) && comment.getParentId()==null;
        if(formal && !mentorAnswers.getObject().publish(commentId)) {
            commentMapper.rejectAdminReview(commentId);return;
        }
        int rows = commentMapper.update(new LambdaUpdateWrapper<Comment>()
                .set(Comment::getStatus, CommentStatus.NORMAL.getCode())
                .set(Comment::getAuditStatus, AuditStatus.PASS.getCode())
                .eq(Comment::getId, commentId)
                .eq(Comment::getStatus, CommentStatus.PENDING.getCode())
                .eq(Comment::getAuditStatus, AuditStatus.PENDING.getCode()));

        if (rows <= 0) {
            return;
        }

        if(formal)community.firstPublished(commentId);
        if (comment.getParentId() != null) {
            commentMapper.increaseReplyCount(comment.getParentId());
        }

        TargetType targetType = TargetType.fromCode(comment.getTargetType());
        if (targetType != null) {
            increaseTargetCommentCount(targetType, comment.getTargetId());
        }

        Comment parent = null;
        if (comment.getParentId() != null) {
            parent = community.get(comment.getParentId());
        }

        new ApprovedCommentNotifications(commentMapper, notifyService, userService, subjects, community)
                .send(comment, parent, comment.getUserId(), formal);

        log.info("[CommentService.activateCommentAfterAuditPass][完成] commentId={}", commentId);
    }

    private void increaseTargetCommentCount(TargetType type, Long targetId) {
        if (type == TargetType.POST || type == TargetType.ACTIVITY || type == TargetType.EXAM)
            subjects.require(type).commentApproved(targetId);
    }
}
