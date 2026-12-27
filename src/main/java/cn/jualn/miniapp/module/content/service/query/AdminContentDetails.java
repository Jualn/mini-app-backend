package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.content.mapper.AdminContentDetailRow;
import cn.jualn.miniapp.module.content.mapper.AdminContentMapper;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.target.AdminQaContextReader;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.governance.PostManagementQueries;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordService;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AdminContentDetails {
    private final CurrentAuthorization authorization;
    private final GrowthManagementTargets targets;
    private final GrowthRecordAccess growthAccess;
    private final GrowthRecordService growthRecords;
    private final AdminContentMapper mapper;
    private final PostManagementQueries community;
    private final CommentGovernanceService comments;
    private final PostOrganizationService organization;
    private final AdminQaContextReader qa;
    private final ContentItems projection;
    private final ContentAttachments attachments;

    public AdminContentDetail getContentDetail(AdminContentType type, Long contentId) {
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        if (!targets.require(type.getCode(), contentId, actor, "POST_MODERATE", "content:read")) {
            String namespace = type == AdminContentType.POST ? "POST" : comments.managementNamespace(contentId);
            if ("ARTICLE".equals(namespace)) {
                throw ContractProblemException.forbidden("无权限访问");
            }
            authorization.require(actor, namespace, "content:read");
        }
        return detail(type, contentId, actor, Purpose.MODERATION);
    }

    /** Report has established the case. Recheck its actual target, without granting ordinary content actions. */
    public AdminContentDetail getContentDetailForReport(AdminContentType type, Long contentId) {
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        if (!targets.require(type.getCode(), contentId, actor, "REPORT_HANDLE", "report:read")) {
            authorization.require(actor, "REPORT", "report:read");
        }
        if (type == AdminContentType.COMMENT && "ARTICLE".equals(comments.managementNamespace(contentId))) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        return detail(type, contentId, actor, Purpose.REPORT_EVIDENCE);
    }

    private AdminContentDetail detail(AdminContentType type, Long contentId, long actor, Purpose purpose) {
        if (type == null) {
            throw ContractProblemException.badRequest("仅支持帖子和评论");
        }
        if (contentId == null) {
            throw ContractProblemException.notFound("目标资源不存在");
        }
        AdminContentDetailRow row = type == AdminContentType.POST
                ? mapper.selectPostDetail(contentId)
                : mapper.selectCommentDetail(contentId);
        if (row == null) {
            throw ContractProblemException.notFound("内容不存在");
        }

        AdminContentDetail detail = projection.detail(row);
        var resolved = targets.resolve(type.getCode(), contentId);
        detail.setManagementTarget(resolved.target());
        var link = resolved.growth();
        detail.setGrowthRecord(link);
        if (type == AdminContentType.POST) {
            var dictionary = organization.project(List.of(row.getId()),
                    row.getCategoryId() == null ? List.of() : List.of(row.getCategoryId()));
            detail.setPostOrganization(ContentItems.organization(row, dictionary));
            if (link == null && PostType.isCommunityCode(row.getPostType())) {
                attachCommunityState(detail, contentId, actor, purpose);
            }
        } else if (purpose == Purpose.MODERATION) {
            boolean historyAllowed = link == null
                    || growthAccess.allowedAdmin(link.postId(), actor, "POST_MODERATE", "content:read");
            detail.setManagementHistory(historyAllowed ? comments.managementHistory(contentId) : List.of());
        }

        // Growth has its own retained-media projection and must never depend on the ordinary live-subject query.
        detail.setAttachments(link == null ? attachments.attachments(type, row) : List.of());
        if (type == AdminContentType.COMMENT && purpose == Purpose.MODERATION) {
            AdminCommentContexts.attach(mapper, authorization.current(actor), List.of(detail));
        }
        detail.setContext(buildContext(type, row));
        detail.setQaContext(purpose == Purpose.REPORT_EVIDENCE
                ? qa.reportEvidence(type.getCode(), contentId) : qa.management(type.getCode(), contentId));
        // Do not fabricate generic audit history from subject-specific management events.
        detail.setHistory(List.of());
        if (link != null) {
            attachGrowthState(detail, type, contentId, actor, purpose, link);
        } else if (purpose == Purpose.MODERATION) {
            ContentItems.restrictPlatformActions(detail, authorization.current(actor));
        }
        if (purpose == Purpose.REPORT_EVIDENCE) {
            detail.setAvailableActions(List.of());
        }
        return detail;
    }

    private void attachCommunityState(AdminContentDetail detail, long id, long actor, Purpose purpose) {
        var state = purpose == Purpose.REPORT_EVIDENCE ? community.reportEvidence(id) : community.get(id, actor);
        detail.setCommunityLifecycle(state.lifecycle());
        detail.setManagementHistory(state.history());
        detail.setEditableEtag(state.editableEtag());
        var actions = new ArrayList<>(detail.getAvailableActions());
        if (state.restorable()) {
            actions.add("restore");
        }
        if (state.curatable()) {
            actions.add("change-category");
        }
        detail.setAvailableActions(actions);
    }

    private void attachGrowthState(AdminContentDetail detail, AdminContentType type, long id, long actor,
                                   Purpose purpose, GrowthRecord.Link link) {
        var decision = authorization.current(actor);
        var state = purpose == Purpose.REPORT_EVIDENCE
                ? growthRecords.management(link.postId(), actor, "REPORT_HANDLE", "report:read")
                : growthRecords.management(link.postId(), actor, "POST_MODERATE", "content:read");
        detail.setAttachments(List.of());
        detail.setEditableEtag(state.editableEtag());
        if (type == AdminContentType.POST) {
            detail.setManagementHistory(state.managementHistory());
        }
        detail.setGrowthLifecycle(state.growthLifecycle());
        detail.setGrowthMedia(attachments.growthPreviews(state.growthMedia()));
        detail.setCommunityLifecycle(null);
        if (purpose == Purpose.MODERATION) {
            detail.setAvailableActions(growthActions(detail, type, id, decision, state));
        }
    }

    private List<String> growthActions(AdminContentDetail detail, AdminContentType type, long id, Decision decision,
                                       GrowthRecordService.Management state) {
        var actions = new ArrayList<String>();
        var lifecycle = state.growthLifecycle();
        if (lifecycle.authorDeleted()) {
            return actions;
        }
        String dispose = type == AdminContentType.POST ? "post:dispose" : "comment:dispose";
        var link = detail.getGrowthRecord();
        if (growthAccess.allowed(decision, link, "POST_MODERATE", "content:read", dispose)) {
            if (type == AdminContentType.COMMENT) {
                if (comments.canRestore(id)) {
                    actions.add("restore");
                } else if ("published".equals(detail.getStatus())) {
                    actions.add("take-down");
                }
            } else if (!lifecycle.adminHidden()) {
                actions.add("take-down");
            } else if ("PASSED".equals(lifecycle.safety())
                    && state.managementHistory().stream().anyMatch(event -> "TAKE_DOWN".equals(event.action()))) {
                actions.add("restore");
            }
        }
        if (type == AdminContentType.POST && !lifecycle.adminHidden()
                && growthAccess.allowed(decision, link, "POST_MODERATE", "content:read", "post:curate")) {
            actions.add("change-category");
        }
        return actions;
    }

    private List<AdminContentDetail.ContextItem> buildContext(
            AdminContentType type,
            AdminContentDetailRow row) {
        List<AdminContentDetail.ContextItem> context = new ArrayList<>();
        if (type == AdminContentType.POST) {
            context.add(contextItem("内容来源", "用户发布"));
            context.add(contextItem("关联评论", valueOrZero(row.getCommentCount()) + " 条"));
        } else {
            TargetType targetType = TargetType.fromCode(row.getTargetType());
            context.add(contextItem("所属目标", targetType == null ? "未知类型" : targetType.getDesc()));
            context.add(contextItem("评论层级", row.getParentId() == null ? "一级评论" : "回复"));
            context.add(contextItem("子回复", valueOrZero(row.getCommentCount()) + " 条"));
        }
        context.add(contextItem("待处理举报", valueOrZero(row.getReportCount()) + " 条"));
        return context;
    }

    private AdminContentDetail.ContextItem contextItem(String label, String value) {
        AdminContentDetail.ContextItem item = new AdminContentDetail.ContextItem();
        item.setLabel(label);
        item.setValue(value);
        return item;
    }

    private long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }

    private enum Purpose {
        MODERATION,
        REPORT_EVIDENCE
    }
}
