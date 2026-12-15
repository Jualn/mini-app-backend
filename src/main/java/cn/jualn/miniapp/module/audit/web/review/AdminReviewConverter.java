package cn.jualn.miniapp.module.audit.web.review;

import cn.jualn.miniapp.module.audit.model.SafetyReviewProjection;
import cn.jualn.miniapp.module.audit.service.review.DecideReviewCommand;
import cn.jualn.miniapp.module.audit.service.review.ReviewDetail;
import cn.jualn.miniapp.module.audit.service.review.ReviewQueueItem;
import cn.jualn.miniapp.module.audit.service.review.ReviewQueuePage;
import cn.jualn.miniapp.module.audit.service.review.ReviewQueueQuery;
import org.springframework.stereotype.Component;

@Component
public class AdminReviewConverter {

    public ReviewQueueQuery toQuery(ReviewQueueRequest query) {
        return ReviewQueueQuery.builder()
                .keyword(query.getKeyword()).growthType(query.getGrowthType()).growthOrganizationId(query.getGrowthOrganizationId())
                .targetType(query.getTargetType())
                .riskLevel(query.getRiskLevel())
                .tab(query.getTab())
                .sort(query.getSort())
                .cursor(query.getCursor())
                .pageSize(query.getPageSize())
                .build();
    }

    public DecideReviewCommand toCommand(
            Long taskId,
            Long operatorId,
            String idempotencyKey,
            AdminReviewDecisionRequest request) {
        return DecideReviewCommand.builder()
                .taskId(taskId)
                .operatorId(operatorId)
                .idempotencyKey(idempotencyKey)
                .action(request.getAction())
                .reasonCode(request.getReasonCode())
                .remark(request.getRemark())
                .build();
    }

    public AdminReviewPageResponse toPageResponse(ReviewQueuePage source) {
        AdminReviewPageResponse target = new AdminReviewPageResponse();
        target.setItems(source.getItems().stream().map(this::toItemResponse).toList());
        target.setTotal(source.getTotal());
        target.setHasMore(source.getHasMore());
        target.setNextCursor(source.getNextCursor());
        target.setPageSize(source.getPageSize());
        AdminReviewPageResponse.Summary summary = new AdminReviewPageResponse.Summary();
        summary.setPending(source.getSummary().getPending());
        summary.setHighRisk(source.getSummary().getHighRisk());
        summary.setTodayCompleted(source.getSummary().getTodayCompleted());
        summary.setOldestWaitingMinutes(source.getSummary().getOldestWaitingMinutes());
        target.setSummary(summary);
        return target;
    }

    public AdminReviewDetailResponse toDetailResponse(ReviewDetail source) {
        AdminReviewDetailResponse target = new AdminReviewDetailResponse();
        copyItem(source, target);
        target.setGrowthMedia(source.getGrowthMedia());
        target.setContent(source.getContent());
        target.setQaContext(source.getQaContext());
        var evidence = source.getEvidence();
        if (evidence != null) {
            target.setEvidence(new SafetyReviewResponse.Evidence(evidence.submissionVersion(), evidence.complete(),
                    evidence.checks().stream().map(this::toCheck).toList()));
        }

        target.setAttachments(source.getAttachments().stream().map(item -> {
            AdminReviewDetailResponse.Attachment vo = new AdminReviewDetailResponse.Attachment();
            vo.setId(stringValue(item.getId()));
            vo.setType(item.getType());
            vo.setName(item.getName());
            vo.setUrl(item.getUrl());
            return vo;
        }).toList());
        AdminReviewDetailResponse.MachineAudit machine = new AdminReviewDetailResponse.MachineAudit();
        machine.setTraceId(source.getMachineAudit().getTraceId());
        machine.setProvider(source.getMachineAudit().getProvider());
        machine.setSuggest(source.getMachineAudit().getSuggest());
        machine.setRiskScore(source.getMachineAudit().getRiskScore());
        machine.setMatchedLabels(source.getMachineAudit().getMatchedLabels());
        target.setMachineAudit(machine);
        AdminReviewDetailResponse.TargetContext context = new AdminReviewDetailResponse.TargetContext();
        context.setTargetType(source.getTargetContext().getTargetType());
        context.setTargetId(stringValue(source.getTargetContext().getTargetId()));
        context.setTargetStatus(source.getTargetContext().getTargetStatus());
        context.setParentId(stringValue(source.getTargetContext().getParentId()));
        target.setTargetContext(context);
        target.setHistory(source.getHistory().stream().map(item -> {
            AdminReviewDetailResponse.HistoryEntry vo = new AdminReviewDetailResponse.HistoryEntry();
            vo.setId(stringValue(item.getId()));
            vo.setTaskId(item.getTaskId());vo.setSubmissionVersion(item.getSubmissionVersion());
            vo.setEventType(item.getEventType());
            vo.setSource(item.getSource());
            vo.setResult(item.getResult());
            vo.setReason(item.getReason());
            vo.setOperatorId(stringValue(item.getOperatorId()));
            vo.setCreatedAt(item.getCreatedAt());
            return vo;
        }).toList());
        return target;
    }

    private AdminReviewItemResponse toItemResponse(ReviewQueueItem source) {
        AdminReviewItemResponse target = new AdminReviewItemResponse();
        copyItem(source, target);
        return target;
    }

    private void copyItem(ReviewQueueItem source, AdminReviewItemResponse target) {
        target.setGrowthRecord(source.getGrowthRecord());
        var location = source.getManagementTarget();
        if (location != null) {
            target.setManagementTarget(new AdminReviewItemResponse.ManagementTarget(location.namespace(),
                    new AdminReviewItemResponse.BusinessTarget(
                            location.businessTarget().type(), location.businessTarget().organizationId())));
        }
        var round = source.getReview();
        if (round != null) {
            target.setReview(new SafetyReviewResponse.Round(round.submissionVersion(), round.scene(), round.namespace(),
                    new SafetyReviewResponse.BusinessTarget(round.businessTarget().type()), round.submissionKind(),
                    round.state(), round.previousTaskId(), round.supersededByTaskId(), round.decisionOrigin(),
                    round.invalidationReason()));
        }
        target.setTaskId(stringValue(source.getTaskId()));
        target.setTargetId(stringValue(source.getTargetId()));
        target.setTargetType(source.getTargetType());
        target.setTitle(source.getTitle());
        target.setContentPreview(source.getContentPreview());
        target.setRiskLevel(source.getRiskLevel());
        target.setRiskScore(source.getRiskScore());
        target.setMachineConclusion(source.getMachineConclusion());
        target.setMatchedLabels(source.getMatchedLabels());
        target.setSourceType(source.getSourceType());
        target.setSubmittedAt(source.getSubmittedAt());
        target.setWaitingMinutes(source.getWaitingMinutes());
        target.setReportCount(source.getReportCount());
        target.setAttachmentCount(source.getAttachmentCount());
        target.setStatus(source.getStatus());
        AdminReviewItemResponse.Author author = new AdminReviewItemResponse.Author();
        author.setId(stringValue(source.getAuthor().getId()));
        author.setNickname(source.getAuthor().getNickname());
        author.setAvatarUrl(source.getAuthor().getAvatarUrl());
        author.setAccountStatus(source.getAuthor().getAccountStatus());
        author.setJoinedAt(source.getAuthor().getJoinedAt());
        target.setAuthor(author);
    }

    private SafetyReviewResponse.Check toCheck(SafetyReviewProjection.Check check) {
        var facts = check.providerFacts();
        return new SafetyReviewResponse.Check(check.checkId(), check.inputReference(), check.required(),
                check.executionState(), check.result(), check.provider(), check.traceId(),
                facts == null ? null : new SafetyReviewResponse.Facts(
                        facts.resultCode(), facts.suggestion(), facts.matchedLabels(), facts.detail()),
                check.supersedesCheckId());
    }

    private String stringValue(Long value) {
        return value == null ? null : value.toString();
    }
}
