package cn.jualn.miniapp.module.learningtask.service.receipt;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.TaskSnapshot;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.publication.AudiencePreviewState;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import java.time.Clock;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;

/** Claims, fingerprint comparison, replay and durable audit participate in the calling transaction. */
@Service
public class LearningTaskReceipts {
    private final AdminAuditJournal managementAudit;
    private final LearningTaskLedgerMapper ledger;
    private final LearningTaskProviders providers;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final AudiencePreviewState eligibility;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskReceipts(
            AdminAuditJournal managementAudit,
            LearningTaskLedgerMapper ledger,
            LearningTaskProviders providers,
            LockedTaskState state,
            TaskSnapshots snapshots,
            AudiencePreviewState eligibility,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.managementAudit = managementAudit;
        this.ledger = ledger;
        this.providers = providers;
        this.state = state;
        this.snapshots = snapshots;
        this.eligibility = eligibility;
        this.storage = storage;
        this.clock = clock;
    }

    private static String auditResource(String operation) {
        return switch (operation) {
            case "reviewLearningTaskSubmission" -> "LEARNING_SUBMISSION";
            case "revokeLearningTaskAssignment", "changeLearningTaskAssignmentWindow", "correctLearningTaskReview" ->
                    "LEARNING_ASSIGNMENT";
            default -> "LEARNING_TASK";
        };
    }

    public TaskSnapshot once(long actor, boolean user, String operation, long target, String key, Object body, Supplier<TaskSnapshot> work) {
        if (!user && target > 0 && !operation.toLowerCase(java.util.Locale.ROOT).contains("preview"))
            managementAudit.confirmed(actor, operation,
                    auditResource(operation), Long.toString(target));
        var request = request(actor, user, operation, target, key, body);
        ledger.claim(request);
        var stored = ledger.lockRequest(request);
        if (!"PERSON_V66".equals(stored.getContractRevision())) throw conflict("idempotency-conflict");
        if (!request.getFingerprint().equals(stored.getFingerprint())) {
            throw conflict("idempotency-conflict");
        }
        if (stored.getResult() != null) {
            TaskSnapshot replay = storage.read(stored.getResult(), TaskSnapshot.class);
            if ("previewLearningTaskAudience".equals(operation)) {
                var current = state.task(target);
                var preview = eligibility.readPreview(target, replay.preview().previewId(), actor);
                return snapshots.result(current, null, null, eligibility.previewDetail(preview), TaskRules.precision(PlatformTime.businessNow(clock)));
            }
            if ("createLearningTask".equals(operation)) {
                LearningTask current = state.task(replay.task().taskId());
                providers.authorize(TaskAction.CREATE, current.getId(), current.getCreatedBy());
            }
            return replay;
        }
        TaskSnapshot result = work.get();
        providers.finish(actor, user);
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                providers.finish(actor, user);
            }
        });
        request.setResult(storage.write(result));
        if (ledger.finish(request) != 1) {
            throw new IllegalStateException("LearningTask request result was not persisted");
        }
        if (!user && !operation.toLowerCase(java.util.Locale.ROOT).contains("preview"))
            managementAudit.operation(java.util.UUID.randomUUID().toString(), actor, operation,
                    auditResource(operation),
                    Long.toString(target > 0 ? target : result.task().taskId()),
                    cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.utcBusiness(TaskRules.precision(PlatformTime.businessNow(clock))));
        return result;
    }

    public LearningTaskLedgerMapper.Request request(long actor, boolean user, String operation, long target, String key, Object body) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,128}")) {
            throw cn.jualn.miniapp.common.exception.ContractProblemException.validation(
                    new cn.jualn.miniapp.common.exception.ContractProblemException.Violation(
                            "header", "#/Idempotency-Key", "INVALID_VALUE", "Use 1-128 ASCII letters, digits, underscores or hyphens"));
        }
        LearningTaskLedgerMapper.Request request = new LearningTaskLedgerMapper.Request();
        request.setActorScope((user ? "USER:" : "ADMIN:") + actor);
        request.setOperation(operation);
        request.setTargetId(target);
        request.setRequestKey(key);
        request.setFingerprint(TaskFingerprint.hash(storage.write(body)));
        request.setCreatedAt(TaskRules.precision(PlatformTime.businessNow(clock)));
        return request;
    }
}
