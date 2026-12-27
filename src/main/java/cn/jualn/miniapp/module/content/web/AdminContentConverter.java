package cn.jualn.miniapp.module.content.web;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.governance.AdminContentAction;
import cn.jualn.miniapp.module.content.service.governance.ModerateContentCommand;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetail;
import cn.jualn.miniapp.module.content.service.query.AdminContentItem;
import cn.jualn.miniapp.module.content.service.query.AdminContentPage;
import cn.jualn.miniapp.module.content.service.query.ContentPageQuery;
import org.springframework.stereotype.Component;

@Component
public class AdminContentConverter {

    public ContentPageQuery toQuery(AdminContentPageRequest query) {
        return ContentPageQuery.builder()
                .keyword(trimToNull(query.getKeyword())).growthType(query.getGrowthType()).growthOrganizationId(query.getGrowthOrganizationId())
                .type(query.getType()).postType(query.getPostType()).categoryId(query.getCategoryId()).topicId(query.getTopicId())
                .status(query.getStatus())
                .feature(query.getFeature())
                .sort(query.getSort())
                .cursor(query.getCursor())
                .pageSize(query.getPageSize())
                .build();
    }

    public AdminContentType toType(String value) {
        AdminContentType type = AdminContentType.fromCode(value);
        if (type == null) {
            throw ContractProblemException.badRequest("仅支持 post 或 comment");
        }
        return type;
    }

    public ModerateContentCommand toCommand(
            Long operatorId,
            String type,
            Long contentId,
            String action,
            AdminContentActionRequest request) {
        AdminContentAction parsedAction = AdminContentAction.fromCode(action);
        if (parsedAction == null) {
            throw ContractProblemException.conflict("conflict", "不支持的内容管理动作");
        }
        return ModerateContentCommand.builder()
                .operatorId(operatorId)
                .type(toType(type))
                .contentId(contentId)
                .action(parsedAction)
                .reason(request == null ? null : trimToNull(request.getReason()))
                .build();
    }

    public AdminContentPageResponse toPageResponse(AdminContentPage page) {
        return AdminContentPageResponse.builder()
                .items(page.getItems().stream().map(this::toItemResponse).toList())
                .summary(AdminContentPageResponse.Summary.builder()
                        .published(page.getSummary().getPublished())
                        .pending(page.getSummary().getPending())
                        .reported(page.getSummary().getReported())
                        .removedToday(page.getSummary().getRemovedToday())
                        .build())
                .hasMore(page.getHasMore())
                .nextCursor(page.getNextCursor())
                .pageSize(page.getPageSize())
                .build();
    }

    public AdminContentDetailResponse toDetailResponse(AdminContentDetail detail) {
        AdminContentDetailResponse response = new AdminContentDetailResponse();
        copyListFields(detail, response);
        response.setManagementHistory(detail.getManagementHistory());
        response.setEditableEtag(detail.getEditableEtag());
        response.setGrowthMedia(detail.getGrowthMedia());
        response.setGrowthLifecycle(detail.getGrowthLifecycle());
        response.setContent(detail.getContent());
        response.setQaContext(detail.getQaContext());
        response.setRejectReason(detail.getRejectReason());

        AdminContentDetailResponse.Author author = new AdminContentDetailResponse.Author();
        author.setAvatarText(detail.getAuthor().getAvatarText());
        author.setStatusLabel(detail.getAuthor().getStatusLabel());
        author.setJoinedAt(detail.getAuthor().getJoinedAt());
        response.setAuthor(author);

        response.setAttachments(detail.getAttachments().stream().map(item -> {
            AdminContentDetailResponse.Attachment target = new AdminContentDetailResponse.Attachment();
            target.setId(item.getId());
            target.setType(item.getType());
            target.setName(item.getName());
            target.setUrl(item.getUrl());
            return target;
        }).toList());
        response.setContext(detail.getContext().stream().map(item -> {
            AdminContentDetailResponse.ContextItem target = new AdminContentDetailResponse.ContextItem();
            target.setLabel(item.getLabel());
            target.setValue(item.getValue());
            return target;
        }).toList());
        response.setHistory(detail.getHistory().stream().map(item -> {
            AdminContentDetailResponse.HistoryItem target = new AdminContentDetailResponse.HistoryItem();
            target.setTitle(item.getTitle());
            target.setDetail(item.getDetail());
            target.setOperator(item.getOperator());
            target.setCreatedAt(item.getCreatedAt());
            target.setTone(item.getTone());
            return target;
        }).toList());
        return response;
    }

    private AdminContentItemResponse toItemResponse(AdminContentItem item) {
        AdminContentItemResponse response = new AdminContentItemResponse();
        copyListFields(item, response);
        return response;
    }

    private void copyListFields(AdminContentItem item, AdminContentItemResponse response) {
        response.setGrowthRecord(item.getGrowthRecord());
        var location = item.getManagementTarget();
        if (location != null) {
            response.setManagementTarget(new AdminContentItemResponse.ManagementTarget(location.namespace(),
                    new AdminContentItemResponse.BusinessTarget(
                            location.businessTarget().type(), location.businessTarget().organizationId())));
        }
        response.setCommunityLifecycle(item.getCommunityLifecycle());
        response.setQaSummary(item.getQaSummary());
        var comment = item.getCommentContext();
        if (comment != null) {
            response.setCommentContext(new AdminContentItemResponse.CommentContext(comment.targetKind(), comment.level(),
                    comment.targetId(), comment.targetTitle(), comment.targetContentPreview(),
                    comment.parentCommentId(), comment.parentContentPreview(), comment.parentAuthorName()));
        }
        response.setId(item.getId().toString());
        response.setType(item.getType());
        response.setPostOrganization(item.getPostOrganization());
        response.setTitle(item.getTitle());
        response.setContentPreview(item.getContentPreview());
        response.setAuthorName(item.getAuthorName());
        response.setAuthorId(item.getAuthorId().toString());
        response.setStatus(item.getStatus());
        response.setAuditStatus(item.getAuditStatus());
        response.setIsPinned(item.getPinned());
        response.setIsFeatured(item.getFeatured());
        response.setReportCount(item.getReportCount());
        AdminContentItemResponse.Metrics metrics = new AdminContentItemResponse.Metrics();
        metrics.setViews(item.getViewCount());
        metrics.setLikes(item.getLikeCount());
        metrics.setComments(item.getCommentCount());
        metrics.setShares(item.getShareCount());
        response.setMetrics(metrics);
        response.setPublishedAt(item.getPublishedAt());
        response.setUpdatedAt(item.getUpdatedAt());
        response.setAvailableActions(item.getAvailableActions());
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
