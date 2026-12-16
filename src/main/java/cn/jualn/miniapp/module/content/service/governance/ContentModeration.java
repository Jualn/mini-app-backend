package cn.jualn.miniapp.module.content.service.governance;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.comment.service.governance.ModerateCommentCommand;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.post.service.governance.PostGovernanceService;
import cn.jualn.miniapp.module.post.service.governance.PostModerationCommand;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class ContentModeration {
    private final CurrentAuthorization authorization;
    private final PostGovernanceService postService;
    private final CommentGovernanceService commentService;
    private final GrowthManagementTargets growthTargets;

    /** Report owns the transaction: lock the target before any pending report rows. */
    public void lockReportTarget(AdminContentType type, long id) {
        if (type == AdminContentType.POST) {
            postService.lockForReport(id);
        } else {
            commentService.lockForReport(id);
        }
    }

    public void authorizeDisposal(AdminContentType type, Long id, long actor) {
        String permission = type == AdminContentType.POST ? "post:dispose" : "comment:dispose";
        if (growthTargets.require(type.getCode(), id, actor, "POST_MODERATE", "content:read", permission)) {
            return;
        }
        String namespace = type == AdminContentType.POST ? "POST" : commentService.managementNamespace(id);
        authorization.require(actor, namespace, permission);
    }

    public void executeAction(ModerateContentCommand command) {
        if (command == null || command.getOperatorId() == null || command.getType() == null
                || command.getContentId() == null || command.getAction() == null) {
            throw ContractProblemException.conflict("conflict", "内容管理操作参数不完整");
        }
        String reason = trimToNull(command.getReason());
        if ((command.getAction() == AdminContentAction.TAKE_DOWN
                || command.getAction() == AdminContentAction.RESTORE) && reason == null) {
            throw ContractProblemException.conflict("conflict", "下架或恢复必须填写原因");
        }

        if (command.getType() == AdminContentType.POST) {
            executePostAction(command, reason);
            return;
        }
        executeCommentAction(command, reason);
    }

    /** An authorized case permits only a takedown, not ordinary moderation. */
    public void executeReportTakeDown(ModerateContentCommand command) {
        if (command == null || command.getAction() != AdminContentAction.TAKE_DOWN) {
            throw ContractProblemException.conflict("conflict", "操作不合法");
        }
        if (command.getType() == AdminContentType.POST) {
            postService.takeDownReportedPost(postCommand(command, command.getReason()));
        } else {
            commentService.takeDownReportedComment(commentCommand(command, command.getReason()));
        }
    }

    private PostModerationCommand postCommand(ModerateContentCommand command, String reason) {
        return PostModerationCommand.builder()
                .operatorId(command.getOperatorId())
                .postId(command.getContentId())
                .reason(reason)
                .build();
    }

    private ModerateCommentCommand commentCommand(ModerateContentCommand command, String reason) {
        return ModerateCommentCommand.builder()
                .operatorId(command.getOperatorId())
                .commentId(command.getContentId())
                .reason(reason)
                .build();
    }

    private void executePostAction(ModerateContentCommand command, String reason) {
        PostModerationCommand action = postCommand(command, reason);
        switch (command.getAction()) {
            case PIN -> postService.pinPost(action);
            case UNPIN -> postService.unpinPost(action);
            case FEATURE -> postService.featurePost(action);
            case UNFEATURE -> postService.unfeaturePost(action);
            case TAKE_DOWN -> postService.takeDownPost(action);
            case RESTORE -> postService.restorePost(action);
        }
    }

    private void executeCommentAction(ModerateContentCommand command, String reason) {
        if (command.getAction() != AdminContentAction.TAKE_DOWN
                && command.getAction() != AdminContentAction.RESTORE) {
            throw ContractProblemException.conflict("conflict", "评论不支持置顶或推荐");
        }
        ModerateCommentCommand action = commentCommand(command, reason);
        if (command.getAction() == AdminContentAction.TAKE_DOWN) {
            commentService.takeDownComment(action);
        } else {
            commentService.restoreComment(action);
        }
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
