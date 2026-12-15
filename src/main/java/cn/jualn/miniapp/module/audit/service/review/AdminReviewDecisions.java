package cn.jualn.miniapp.module.audit.service.review;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.management.ActivityReviewService;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditSource;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.post.service.governance.PostGovernanceService;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Receipt replay and owner effects belong to the same locked decision transaction. */
@Service
@RequiredArgsConstructor
public class AdminReviewDecisions {
    private final ReviewTargetAccess targets;
    private final AdminAuditJournal managementAudit;
    private final ContentSafetyReviewService reviews;
    private final ContentAuditLogMapper contentAuditLogMapper;
    private final PostGovernanceService postService;
    private final CommentGovernanceService commentService;
    private final ActivityReviewService activityService;

    private static final Set<String> REJECT_REASON_CODES =
            Set.of("illegal", "abuse", "advertising", "false-info", "other");

    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void decide(DecideReviewCommand command) {
        validateDecision(command);
        var round=reviews.find(command.getTaskId());
        if (round != null) {
            targets.authorizeRound(round, command.getOperatorId(), true);
            if (contentAuditLogMapper.selectManualDecisionByIdempotencyKey(command.getIdempotencyKey()) == null) {
                reviews.guardMentorPublication(command.getTaskId(), command.getOperatorId());
            }
        }
        ContentAuditLog task;
        if(round==null) {
            task=contentAuditLogMapper.selectRiskTaskForUpdate(command.getTaskId());
            if(task==null) throw ContractProblemException.notFound("审核任务不存在");
            targets.authorizeReview(command.getOperatorId(),task.getTargetType(),task.getTargetId(),true);
        } else {
            targets.authorizeRound(round,command.getOperatorId(),true);
            task=ContentAuditLog.builder().targetType(round.getTargetType()).targetId(round.getTargetId()).reviewTaskId(round.getTaskId()).build();
        }
        var prior=contentAuditLogMapper.selectManualDecisionByIdempotencyKey(command.getIdempotencyKey());
        if(prior!=null) {
            if(round==null && !Objects.equals(command.getTaskId(),contentAuditLogMapper.selectRepresentativeRiskTaskId(task.getTargetType(),task.getTargetId())))
                throw new ReviewConflict("review-legacy-unresolved");
            assertSameIdempotentDecision(task,command,prior);return;
        }
        if(round==null) throw new ReviewConflict("review-legacy-unresolved");
        String inactive=reviews.invalidation(round,true);
        round=reviews.lock(round.getTaskId());
        // Re-read receipt after waiting on the target/round lock.
        prior=contentAuditLogMapper.selectManualDecisionByIdempotencyKey(command.getIdempotencyKey());
        if(prior!=null) {assertSameIdempotentDecision(task,command,prior);return;}
        managementAudit.confirmed(command.getOperatorId(),"decideAdminSafetyReview","SAFETY_REVIEW",round.getTaskId().toString());
        if(Set.of("approved","rejected").contains(round.getState())) throw new ReviewConflict("review-already-decided");
        if("superseded".equals(round.getState()) || "target-changed".equals(inactive)) throw new ReviewConflict("review-version-stale");
        if(inactive!=null || Set.of("cancelled","invalidated").contains(round.getState())) throw new ReviewConflict("review-target-inactive");
        var evidence=reviews.evidence(round);
        if(!evidence.complete()) throw new ReviewConflict("review-evidence-incomplete");
        if(!"pending".equals(round.getState()) || ContentSafetyReviewService.activeChecks(evidence).stream().anyMatch(c->!Set.of("pass","review").contains(c.result())))
            throw new ReviewConflict("review-not-decidable");
        boolean approve="approve".equals(command.getAction());
        String reason=decisionReason(command);
        applyTargetDecision(task,command.getOperatorId(),approve,reason);
        contentAuditLogMapper.insert(ContentAuditLog.builder().targetType(task.getTargetType()).targetId(task.getTargetId())
            .reviewTaskId(round.getTaskId()).auditSource(AuditSource.ADMIN_MANUAL.getCode()).adminUserId(command.getOperatorId())
            .adminAction(approve?1:2).adminRemark(reason).idempotencyKey(command.getIdempotencyKey()).finalResult(approve?1:2).build());
        reviews.finishManual(round,approve);
        managementAudit.operation(java.util.UUID.randomUUID().toString(),command.getOperatorId(),"decideAdminSafetyReview","SAFETY_REVIEW",String.valueOf(round.getTaskId()),java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
    }

    private void applyTargetDecision(
            ContentAuditLog task,
            Long operatorId,
            boolean approve,
            String decisionReason) {
        AuditScene scene = AuditScene.fromCode(task.getTargetType());
        if (scene == AuditScene.POST) {
            if (approve) postService.approvePostReview(task.getTargetId(), operatorId, decisionReason);
            else postService.rejectPostReview(task.getTargetId(), operatorId, decisionReason);
            return;
        }
        if (scene == AuditScene.COMMENT) {
            if (approve) commentService.approveCommentReview(task.getTargetId(), operatorId, decisionReason);
            else commentService.rejectCommentReview(task.getTargetId(), operatorId, decisionReason);
            return;
        }
        if (scene == AuditScene.ACTIVITY) {
            if (approve) activityService.approveActivityReview(task.getTargetId(), operatorId, decisionReason);
            else activityService.rejectActivityReview(task.getTargetId(), operatorId, decisionReason);
            return;
        }
        throw ContractProblemException.badRequest("该类型暂未开启人工复核");
    }

    private void validateDecision(DecideReviewCommand command) {
        if (command == null || command.getTaskId() == null || command.getOperatorId() == null
                || !StringUtils.hasText(command.getIdempotencyKey())
                || !Set.of("approve", "reject").contains(command.getAction())) {
            throw ContractProblemException.badRequest("人工审核参数不完整");
        }
        if ("reject".equals(command.getAction())
                && (!StringUtils.hasText(command.getReasonCode())
                || !REJECT_REASON_CODES.contains(command.getReasonCode()))) {
            throw ContractProblemException.badRequest("拒绝时必须选择有效原因");
        }
    }

    private void assertSameIdempotentDecision(
            ContentAuditLog task,
            DecideReviewCommand command,
            ContentAuditLog existing) {
        boolean approve = "approve".equals(command.getAction());
        int action = approve ? AuditStatus.PASS.getCode() : AuditStatus.REJECT.getCode();
        if (!Objects.equals(existing.getReviewTaskId(),task.getReviewTaskId())
                || !Objects.equals(existing.getTargetType(), task.getTargetType())
                || !Objects.equals(existing.getTargetId(), task.getTargetId())
                || !Objects.equals(existing.getAdminUserId(), command.getOperatorId())
                || !Objects.equals(existing.getAdminAction(), action)
                || !Objects.equals(existing.getAdminRemark(), decisionReason(command))) {
            throw new ReviewConflict("review-idempotency-conflict");
        }
    }

    private String decisionReason(DecideReviewCommand command) {
        String remark = trimToNull(command.getRemark());
        if ("approve".equals(command.getAction())) {
            return remark;
        }
        return remark == null ? command.getReasonCode() : command.getReasonCode() + ": " + remark;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
