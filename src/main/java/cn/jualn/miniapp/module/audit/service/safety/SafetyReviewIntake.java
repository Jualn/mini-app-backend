package cn.jualn.miniapp.module.audit.service.safety;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.api.ReserveAuditCommand;
import cn.jualn.miniapp.module.audit.entity.ContentSafetyCheck;
import cn.jualn.miniapp.module.audit.entity.ContentSafetyReview;
import cn.jualn.miniapp.module.audit.mapper.ContentSafetyReviewMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.ReviewAttachment;
import cn.jualn.miniapp.module.content.model.AdminQaProjection;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Freezes the original submission, supersedes its predecessor, and links each reserved check. */
@Service
@RequiredArgsConstructor
public class SafetyReviewIntake {
    private final ContentSafetyReviewMapper mapper;
    private final GrowthManagementTargets growth;
    private final ObjectProvider<MediaQueries> media;
    private final ObjectMapper json;

    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(ReserveAuditCommand input, AuditReservationResult result) {
        if (!ContentSafetyReviewService.supported(input.getAuditScene()) || !result.hasAuditTask()) return;
        var round = new ContentSafetyReview();
        round.setTargetType(input.getAuditScene().getCode());
        round.setTargetId(input.getTargetId());
        round.setSubmissionVersion(UUID.randomUUID().toString());
        round.setManualIntake(result.getManualTaskId() != null);
        round.setState(round.isManualIntake() ? "pending" : "checking");
        round.setCreatedAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE));

        var attachments = new ArrayList<ReviewAttachment>();
        if (input.getAuditScene() == AuditScene.POST) {
            snapshotPost(round, attachments);
        } else if (!snapshotComment(round, attachments)) {
            // An unsupported subject is not admitted to this review queue.
            return;
        }

        var textIds = result.getTextAuditLogIds().isEmpty()
                ? (result.getTextAuditLogId() == null ? List.<Long>of() : List.of(result.getTextAuditLogId()))
                : result.getTextAuditLogIds();
        var ids = new ArrayList<>(textIds);
        for (var item : result.getMediaItems()) ids.add(item.getAuditLogId());
        var growthLink = growth.link(round.getTargetType() == 1 ? "post" : "comment", round.getTargetId());
        if (growthLink != null) round.setGrowthOrganizationId(growthLink.organizationId());
        round.setTaskId(result.getManualTaskId() == null ? ids.get(0) : result.getManualTaskId());
        round.setExpectedChecks(ids.size());
        round.setSnapshotAttachments(ReviewEvidenceJson.encode(json, attachments));

        var previous = mapper.latest(round.getTargetType(), round.getTargetId());
        if (previous != null) round.setPreviousTaskId(previous.getTaskId());
        mapper.insert(round);
        if (previous != null && !ContentSafetyReviewService.terminal(previous.getState())) {
            previous.setState("superseded");
            previous.setSupersededByTaskId(round.getTaskId());
            mapper.save(previous);
        }
        for (long id : ids) {
            var check = new ContentSafetyCheck();
            check.setAuditLogId(id);
            check.setTaskId(round.getTaskId());
            if (textIds.contains(id)) {
                String prefix = round.getTargetType() == 1 ? "text:title-and-content:" : "text:content:";
                check.setInputReference(prefix + textIds.indexOf(id));
            } else {
                var inputMedia = result.getMediaItems().stream()
                        .filter(m -> Objects.equals(m.getAuditLogId(), id)).findFirst()
                        .orElseThrow(ReviewEvidenceJson::unavailable);
                var attachment = attachments.stream()
                        .filter(m -> Objects.equals(m.getUrl(), inputMedia.getMediaUrl())).findFirst()
                        .orElseThrow(ReviewEvidenceJson::unavailable);
                check.setInputReference("attachment:" + attachment.getId());
            }
            mapper.insertCheck(check);
            mapper.link(id, round.getTaskId());
        }
    }

    private void snapshotPost(ContentSafetyReview round, List<ReviewAttachment> attachments) {
        var post = mapper.lockPost(round.getTargetId());
        if (post == null) throw ReviewEvidenceJson.unavailable();
        if ("MENTOR_QA".equals(post.getPostType())) {
            round.setSnapshotQaRelation(ReviewEvidenceJson.encode(json,
                    new AdminQaProjection.Relation(post.getId(), null, null, post.getQuestionVersion())));
        }
        round.setScene("post");
        round.setResourceNamespace("POST");
        round.setBusinessRevision(post.getAuditRevision());
        round.setSnapshotTitle(post.getTitle() == null ? "" : post.getTitle());
        round.setSnapshotContent(post.getContent());
        for (var source : media.getObject().listAttachments(TargetType.POST, post.getId())) {
            var attachment = new ReviewAttachment();
            attachment.setId(source.getId());
            attachment.setType(source.getType().name().toLowerCase(Locale.ROOT));
            attachment.setName(source.getOriginalName() == null ? "附件 " + source.getId() : source.getOriginalName());
            attachment.setUrl(source.getUrl());
            attachments.add(attachment);
        }
    }

    private boolean snapshotComment(ContentSafetyReview round, List<ReviewAttachment> attachments) {
        var comment = mapper.lockComment(round.getTargetId());
        if (comment == null) throw ReviewEvidenceJson.unavailable();
        if (comment.getTargetType() == 1) {
            var question = mapper.post(comment.getTargetId());
            if (question != null && "MENTOR_QA".equals(question.getPostType())) {
                round.setSnapshotQaRelation(ReviewEvidenceJson.encode(json, new AdminQaProjection.Relation(
                        question.getId(), comment.getParentId() == null ? comment.getId() : comment.getParentId(),
                        comment.getReplyToCommentId(), comment.getQuestionVersion())));
            }
        }
        String namespace = switch (comment.getTargetType()) {
            case 1 -> "POST";
            case 2 -> "ACTIVITY";
            case 3 -> "PUBLIC_EVENT";
            default -> null;
        };
        if (namespace == null) return false;
        round.setScene(namespace.equals("POST") ? "post-comment"
                : namespace.equals("ACTIVITY") ? "activity-comment" : "public-event-comment");
        round.setResourceNamespace(namespace);
        round.setBusinessRevision(0L);
        round.setSnapshotTitle("评论 #" + comment.getId());
        round.setSnapshotContent(comment.getContent() == null ? "" : comment.getContent());
        if (comment.getImageUrl() != null && !comment.getImageUrl().isBlank()) {
            var image = new ReviewAttachment();
            image.setId(comment.getId());
            image.setType("image");
            image.setName("评论图片");
            image.setUrl(comment.getImageUrl());
            attachments.add(image);
        }
        return true;
    }
}
