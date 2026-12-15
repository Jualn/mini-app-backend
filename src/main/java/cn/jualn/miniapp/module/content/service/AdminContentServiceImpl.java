package cn.jualn.miniapp.module.content.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.comment.service.governance.ModerateCommentCommand;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.content.bo.*;
import cn.jualn.miniapp.module.content.enums.AdminContentAction;
import cn.jualn.miniapp.module.content.enums.AdminContentType;
import cn.jualn.miniapp.module.post.service.governance.PostModerationCommand;
import cn.jualn.miniapp.module.post.service.governance.PostGovernanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;


@Service
@RequiredArgsConstructor
public class AdminContentServiceImpl implements AdminContentService {
    private final cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization authorization;
    private final PostGovernanceService postService;
    private final CommentGovernanceService commentService;
    private final GrowthManagementTargets growthTargets;
    private final AdminContentQueries queries;

    @Override
    public void lockReportTarget(AdminContentType type, long id) {
        if (type == AdminContentType.POST) postService.lockForReport(id);
        else commentService.lockForReport(id);
    }

    @Override public void authorizeDisposal(AdminContentType type,Long id,long actor) {
        if(growthTargets.require(type.getCode(),id,actor,"POST_MODERATE","content:read",type==AdminContentType.POST?"post:dispose":"comment:dispose"))return;
        authorization.require(actor, type==AdminContentType.POST?"POST":commentService.managementNamespace(id),
                type==AdminContentType.POST?"post:dispose":"comment:dispose");
    }

    @Override public AdminContentDetailBO getContentDetailForReport(AdminContentType type,Long contentId) {
        if(growthTargets.require(type.getCode(),contentId,cn.jualn.miniapp.common.security.AdminStpUtil.STP_LOGIC.getLoginIdAsLong(),"REPORT_HANDLE","report:read"))return queries.reportEvidence(type, contentId);
        authorization.require(cn.jualn.miniapp.common.security.AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "REPORT","report:read");
        return queries.reportEvidence(type, contentId);
    }
    @Override
    public void executeAction(AdminContentActionBO command) {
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

    @Override
    public void executeReportTakeDown(AdminContentActionBO command) {
        if(command==null || command.getAction()!=AdminContentAction.TAKE_DOWN) throw ContractProblemException.conflict("conflict","操作不合法");
        if(command.getType()==AdminContentType.POST) postService.takeDownReportedPost(PostModerationCommand.builder()
                .operatorId(command.getOperatorId()).postId(command.getContentId()).reason(command.getReason()).build());
        else commentService.takeDownReportedComment(ModerateCommentCommand.builder()
                .operatorId(command.getOperatorId()).commentId(command.getContentId()).reason(command.getReason()).build());
    }

    private void executePostAction(AdminContentActionBO command, String reason) {
        PostModerationCommand action = PostModerationCommand.builder()
                .operatorId(command.getOperatorId())
                .postId(command.getContentId())
                .reason(reason)
                .build();
        switch (command.getAction()) {
            case PIN -> postService.pinPost(action);
            case UNPIN -> postService.unpinPost(action);
            case FEATURE -> postService.featurePost(action);
            case UNFEATURE -> postService.unfeaturePost(action);
            case TAKE_DOWN -> postService.takeDownPost(action);
            case RESTORE -> postService.restorePost(action);
        }
    }

    private void executeCommentAction(AdminContentActionBO command, String reason) {
        if (command.getAction() != AdminContentAction.TAKE_DOWN
                && command.getAction() != AdminContentAction.RESTORE) {
            throw ContractProblemException.conflict("conflict", "评论不支持置顶或推荐");
        }
        ModerateCommentCommand action = ModerateCommentCommand.builder()
                .operatorId(command.getOperatorId())
                .commentId(command.getContentId())
                .reason(reason)
                .build();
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
