package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.comment.model.CommentStatus;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.content.mapper.AdminContentDetailRow;
import cn.jualn.miniapp.module.content.mapper.AdminContentListRow;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.post.service.mentor.MentorQuestions;
import cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Summary;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Shared projection of management rows. Action hints never replace the owner's write authorization. */
@Component
@RequiredArgsConstructor
class ContentItems {
    private final ObjectProvider<MentorQuestions> mentorQuestions;
    private final CommentGovernanceService commentService;
    private final GrowthRecordAccess growthAccess;

    List<AdminContentItem> items(List<AdminContentListRow> rows) {
        var questionIds = rows.stream().filter(ContentItems::mentorQuestion)
                .map(AdminContentListRow::getId).distinct().toList();
        Map<Long, Summary> summaries = questionIds.isEmpty() ? Map.of()
                : mentorQuestions.getObject().summaries(questionIds);
        var restoreIds = rows.stream().filter(ContentItems::restoreCandidate)
                .map(AdminContentListRow::getId).distinct().toList();
        Set<Long> restorable = restoreIds.isEmpty() ? Set.of() : commentService.restorableIds(restoreIds);
        return rows.stream().map(row -> {
            var item = new AdminContentItem();
            copyListFields(row, item);
            if (mentorQuestion(row)) item.setQaSummary(summaries.get(row.getId()));
            item.setAvailableActions(availableActions(row, restorable.contains(row.getId())));
            return item;
        }).toList();
    }

    private static boolean mentorQuestion(AdminContentListRow row) {
        return "post".equals(row.getType()) && "MENTOR_QA".equals(row.getPostType());
    }

    AdminContentDetail detail(AdminContentDetailRow row) {
        AdminContentDetail detail = new AdminContentDetail();
        copyListFields(row, detail);
        if (mentorQuestion(row)) detail.setQaSummary(mentorQuestions.getObject().summary(row.getId()));
        detail.setAvailableActions(availableActions(row, restoreCandidate(row) && commentService.canRestore(row.getId())));
        detail.setContent(row.getContent());
        detail.setRejectReason(row.getRejectReason());

        AdminContentDetail.Author author = new AdminContentDetail.Author();
        author.setAvatarText(firstCharacter(row.getAuthorName()));
        author.setStatusLabel(UserStatus.fromCode(row.getAuthorStatus()).getDesc());
        author.setJoinedAt(row.getAuthorCreatedAt());
        author.setPublishedCount(valueOrZero(row.getAuthorPublishedCount()));
        author.setViolationCount(valueOrZero(row.getAuthorViolationCount()));
        detail.setAuthor(author);
        return detail;
    }

    private void copyListFields(AdminContentListRow row, AdminContentItem item) {
        item.setId(row.getId());
        item.setType(row.getType());
        item.setTitle(row.getTitle());
        item.setContentPreview(row.getContentPreview());
        item.setAuthorName(row.getAuthorName());
        item.setAuthorId(row.getAuthorId());
        item.setStatus(row.getStatus());
        item.setAuditStatus(row.getAuditStatus());
        item.setPinned(row.getPinned());
        item.setFeatured(row.getFeatured());
        item.setReportCount(valueOrZero(row.getReportCount()));
        item.setViewCount(row.getViewCount());
        item.setLikeCount(valueOrZero(row.getLikeCount()));
        item.setCommentCount(valueOrZero(row.getCommentCount()));
        item.setShareCount(row.getShareCount());
        item.setPublishedAt(row.getPublishedAt());
        item.setUpdatedAt(row.getUpdatedAt());

    }

    static AdminContentItem.PostOrganization organization(AdminContentListRow row,
                                                         PostOrganizationService.Projection dictionary) {
        return new AdminContentItem.PostOrganization(row.getPostType(),
                dictionary.categories().get(row.getCategoryId()), dictionary.topics().getOrDefault(row.getId(), List.of()));
    }

    void restrictGrowthActions(AdminContentItem item, Decision decision) {
        List<String> actions = new ArrayList<>();
        for (String action : item.getAvailableActions()) {
            String permission = Set.of("pin", "unpin", "feature", "unfeature").contains(action)
                    ? "post:curate" : "post".equals(item.getType()) ? "post:dispose" : "comment:dispose";
            if (growthAccess.allowed(decision, item.getGrowthRecord(), "POST_MODERATE", "content:read", permission)) {
                actions.add(action);
            }
        }
        item.setAvailableActions(List.copyOf(actions));
    }

    // Intersect lifecycle candidates with the caller's actual target permissions.
    // The list already has a batched target map and one authorization decision.
    static void restrictPlatformActions(AdminContentItem item, Decision decision) {
        var target = item.getManagementTarget();
        if (target == null || target.businessTarget() == null ||
                !"PLATFORM".equals(target.businessTarget().type()) ||
                !decision.allows("content:read", target.namespace())) {
            item.setAvailableActions(List.of());
            return;
        }
        boolean post = "post".equals(item.getType());
        item.setAvailableActions(item.getAvailableActions().stream().filter(action -> switch (action) {
            case "pin", "unpin", "feature", "unfeature", "change-category" ->
                    post && "POST".equals(target.namespace()) && decision.allows("post:curate", "POST");
            case "take-down", "restore" -> post
                    ? "POST".equals(target.namespace()) && decision.allows("post:dispose", "POST")
                    : "comment".equals(item.getType()) && decision.allows("comment:dispose", target.namespace());
            default -> false;
        }).toList());
    }

    private static boolean restoreCandidate(AdminContentListRow row) {
        return "comment".equals(row.getType()) && "removed".equals(row.getStatus())
                && row.getRawStatus() != null
                && row.getRawStatus() == CommentStatus.ADMIN_DELETED.getCode()
                && "approved".equals(row.getAuditStatus());
    }

    private List<String> availableActions(AdminContentListRow row, boolean restorable) {
        List<String> actions = new ArrayList<>();
        if ("post".equals(row.getType()) && "published".equals(row.getStatus())) {
            actions.add(Boolean.TRUE.equals(row.getPinned()) ? "unpin" : "pin");
            actions.add(Boolean.TRUE.equals(row.getFeatured()) ? "unfeature" : "feature");
            actions.add("take-down");
        } else if ("comment".equals(row.getType()) && "published".equals(row.getStatus())) {
            actions.add("take-down");
        } else if (restoreCandidate(row) && restorable) {
            actions.add("restore");
        }
        return actions;
    }

    private String firstCharacter(String value) {
        if (!StringUtils.hasText(value)) {
            return "用";
        }
        return new String(Character.toChars(value.codePointAt(0)));
    }

    private long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }
}
