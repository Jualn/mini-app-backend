package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskMapper;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.model.TaskWriteResult;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.credit.TaskCreditAccess;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import cn.jualn.miniapp.module.learningtask.service.submission.TaskMaterialAccess;
import cn.jualn.miniapp.module.learningtask.service.submission.TaskTextScreening;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

/** Candidate preparation and final locked validation bracket the external safety check. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskDrafts {
    private final AdminAuditJournal managementAudit;
    private final LearningTaskMapper tasks;
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final TaskMaterialAccess materials;
    private final TaskArticles articles;
    private final TaskTextScreening screening;
    private final TaskCreditAccess credits;
    private final TransactionTemplate writes;
    private final LearningTaskReceipts receipts;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final TaskVersions versions;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskDrafts(
            AdminAuditJournal managementAudit,
            LearningTaskMapper tasks,
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority, TaskMaterialAccess materials, TaskArticles articles, TaskTextScreening screening, TaskCreditAccess credits,
            PlatformTransactionManager transactionManager,
            LearningTaskReceipts receipts,
            LockedTaskState state,
            TaskSnapshots snapshots,
            TaskVersions versions,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.managementAudit = managementAudit;
        this.tasks = tasks;
        this.ledger = ledger;
        this.authority = authority;
        this.materials = materials;
        this.articles = articles;
        this.screening = screening;
        this.credits = credits;
        this.writes = new TransactionTemplate(transactionManager);
        this.writes.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.versions = versions;
        this.storage = storage;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TaskWriteResult create(SaveDraftCommand c, String key) {
        long actor = this.authority.authorize(TaskAction.CREATE, null, null);
        var request = receipts.request(actor, false, "createLearningTask", 0, key, c);
        TaskWriteResult replay = writes.execute(status -> {
            this.authority.authorize(TaskAction.CREATE, null, null);
            this.authority.creationTarget(actor, c.managementTarget());
            var stored = ledger.findRequest(request);
            if (stored == null) {
                return null;
            }
            if (!request.getFingerprint().equals(stored.getFingerprint())) {
                throw conflict("idempotency-conflict");
            }
            if (stored.getResult() == null) {
                return null;
            }
            TaskWriteResult previous = storage.readReceipt(stored.getResult());
            LearningTask current = state.task(previous.task().taskId());
            this.authority.authorize(TaskAction.CREATE, current.getId(), current.getCreatedBy());
            return previous;
        });
        if (replay != null) {
            return replay;
        }
        TaskDefinition.validate(c, TaskRules.precision(PlatformTime.businessNow(clock)), true);
        this.materials.preparePublicationCapabilities(c.requirements());
        if (c.articleId() != null) {
            this.articles.article(actor, c.articleId());
        }
        this.screening.textSafety(actor, c.title() + "\n" + c.description());
        return writes.execute(status -> {
            this.authority.authorize(TaskAction.CREATE, null, null);
            return receipts.once(actor, false, "createLearningTask", 0, key, c, () -> {
                this.authority.authorize(TaskAction.CREATE, null, null);
                this.authority.creationTarget(actor, c.managementTarget());
                LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
                TaskDefinition.validate(c, now, true);
                this.materials.publicationCapabilities(c.requirements());
                if (c.credit() != null) this.credits.validateCredit(actor, null, c.managementTarget(), c.credit());
                if (c.articleId() != null) {
                    this.articles.article(actor, c.articleId());
                }
                LearningTask t = new LearningTask();
                t.setTitle(c.title());
                t.setDescription(c.description());
                t.setArticleId(c.articleId());
                t.setManagementTarget(c.managementTarget() == null ? null : storage.write(c.managementTarget()));
                t.setRequirements(storage.write(c.requirements()));
                t.setCreditSelection(c.credit() == null ? null : storage.write(c.credit()));
                t.setReplacesTaskId(c.replacesTaskId());
                t.setCarriedAssignmentIds(c.carriedAssignmentIds() == null ? null : storage.write(c.carriedAssignmentIds()));
                if (c.replacesTaskId() != null)
                    this.authority.validateReplacement(actor, c.managementTarget(), c.replacesTaskId(), false);
                t.setAudience(c.audience() == null ? null : storage.write(c.audience()));
                t.setReviewRequired(c.reviewRequired());
                t.setFirstDeadline(TaskRules.precision(c.firstDeadline()));
                t.setDeadlineRevision(1L);
                t.setConfigurationVersion(1L);
                t.setAllowSupplement(c.allowSupplement());
                t.setStatus(TaskStatus.DRAFT.name());
                t.setRevision(1L);
                t.setCreatedBy(actor);
                t.setCreatedAt(now);
                t.setUpdatedAt(now);
                tasks.insert(t);
                return snapshots.result(t, null, null, null, now);
            });
        });
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TaskWriteResult edit(long taskId, EditTaskCommand c, String tag) {
        this.authority.authorize(TaskAction.EDIT, taskId, null);
        LearningTask candidate = writes.execute(status -> edited(taskId, c, tag));
        if (c.requirements() != null) this.materials.preparePublicationCapabilities(c.requirements());
        long actor = this.authority.authorize(TaskAction.EDIT, taskId, null);
        if (c.articlePresent() && c.articleId() != null && !Objects.equals(c.articleId(), writes.execute(s -> state.task(taskId).getArticleId()))) {
            this.articles.article(actor, candidate.getArticleId());
        }
        this.screening.textSafety(actor, candidate.getTitle() + "\n" + candidate.getDescription());
        return writes.execute(status -> {
            Long previousArticle = state.task(taskId).getArticleId();
            LearningTask current = edited(taskId, c, tag);
            if (!snapshots.definition(candidate).equals(snapshots.definition(current))) {
                throw cn.jualn.miniapp.common.exception.ContractProblemException.preconditionFailed();
            }
            if (c.articlePresent() && current.getArticleId() != null && !Objects.equals(previousArticle, current.getArticleId())) {
                this.articles.article(this.authority.authorize(TaskAction.EDIT, taskId, null), current.getArticleId());
            }
            if (c.creditPresent() && c.credit() != null) {
                if (ledger.assignments(taskId).stream().anyMatch(a -> a.getPersonId() == null))
                    throw invalid("credit");
                this.credits.validateCredit(actor, taskId, storage.read(current.getManagementTarget(), UnifiedModels.Target.class), c.credit());
            }
            if (c.carriedAssignmentIds() != null && current.getReplacesTaskId() != null)
                this.authority.validateReplacement(actor, storage.read(current.getManagementTarget(), UnifiedModels.Target.class),
                        current.getReplacesTaskId(), false);
            this.authority.finish(actor, false);
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            state.saveTask(current, now);
            managementAudit.operation(java.util.UUID.randomUUID().toString(), actor, "updateLearningTask", "LEARNING_TASK", Long.toString(taskId), cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.utcBusiness(now));
            return snapshots.result(current, null, null, null, now);
        });
    }

    private LearningTask edited(long taskId, EditTaskCommand c, String tag) {
        this.authority.authorize(TaskAction.EDIT, taskId, null);
        LearningTask t = state.task(taskId);
        this.authority.authorize(TaskAction.EDIT, taskId, null);
        versions.checkTask(tag, t);
        boolean requirementsChanged = c.requirements() != null && !c.requirements().equals(storage.read(t.getRequirements(), TaskRequirements.class))
                || c.reviewRequired() != null && !c.reviewRequired().equals(t.getReviewRequired())
                || c.allowSupplement() != null && c.allowSupplement() != TaskRules.supplements(t)
                || c.creditPresent() && !Objects.equals(c.credit(), storage.credit(t));
        boolean rulesProvided = c.requirements() != null || c.reviewRequired() != null || c.allowSupplement() != null || c.creditPresent();
        boolean draftOnly = c.articlePresent() || c.firstDeadline() != null || c.audience() != null || c.carriedAssignmentIds() != null;
        if (!TaskStatus.DRAFT.name().equals(t.getStatus()) && !TaskStatus.PUBLISHED.name().equals(t.getStatus())) {
            throw conflict("state-conflict");
        }
        if (TaskStatus.PUBLISHED.name().equals(t.getStatus()) && (draftOnly
                || requirementsChanged && ledger.hasParticipation(taskId))) {
            throw conflict("rule-frozen");
        }
        if (!draftOnly && !rulesProvided && c.title() == null && c.description() == null) {
            throw invalid("patch");
        }
        if (c.title() != null) {
            t.setTitle(c.title());
        }
        if (c.description() != null) {
            t.setDescription(c.description());
        }
        if (c.articlePresent()) {
            t.setArticleId(c.articleId());
        }
        if (c.requirements() != null) {
            t.setRequirements(storage.write(c.requirements()));
        }
        if (c.reviewRequired() != null) {
            t.setReviewRequired(c.reviewRequired());
        }
        if (c.allowSupplement() != null) t.setAllowSupplement(c.allowSupplement());
        if (c.carriedAssignmentIds() != null) t.setCarriedAssignmentIds(storage.write(c.carriedAssignmentIds()));
        if (c.creditPresent()) t.setCreditSelection(c.credit() == null ? null : storage.write(c.credit()));
        if (requirementsChanged) t.setConfigurationVersion(TaskRules.configuration(t) + 1);
        if (c.firstDeadline() != null) {
            t.setFirstDeadline(TaskRules.precision(c.firstDeadline()));
        }
        if (c.audience() != null) {
            t.setAudience(storage.write(c.audience()));
        }
        LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
        TaskDefinition.validate(snapshots.definition(t), now, c.firstDeadline() != null);
        if (c.requirements() != null) this.materials.publicationCapabilities(c.requirements());
        return t;
    }
}
