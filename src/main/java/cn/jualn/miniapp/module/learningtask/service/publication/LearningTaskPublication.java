package cn.jualn.miniapp.module.learningtask.service.publication;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningPreview;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningAssignmentMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningPreviewMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.AudiencePreview;
import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.audience.AudienceRules;
import cn.jualn.miniapp.module.learningtask.service.credit.TaskCreditAccess;
import cn.jualn.miniapp.module.learningtask.service.draft.TaskArticles;
import cn.jualn.miniapp.module.learningtask.service.draft.TaskDefinition;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotice;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotices;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskText;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import cn.jualn.miniapp.module.learningtask.service.submission.TaskMaterialAccess;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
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
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

/** Preview, publish and add assignments under a consistent audience proof. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskPublication {
    private final LearningAssignmentMapper assignments;
    private final LearningPreviewMapper previews;
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final TaskMaterialAccess materials;
    private final TaskArticles articles;
    private final TaskCreditAccess credits;
    private final TaskNoticeAcceptance acceptance;
    private final TransactionTemplate writes;
    private final LearningTaskReceipts receipts;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final AudiencePreviewState eligibility;
    private final TaskVersions versions;
    private final TaskNotices noticeFactory;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskPublication(
            LearningAssignmentMapper assignments,
            LearningPreviewMapper previews,
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority, TaskMaterialAccess materials, TaskArticles articles, TaskCreditAccess credits, TaskNoticeAcceptance acceptance,
            PlatformTransactionManager transactionManager,
            LearningTaskReceipts receipts,
            LockedTaskState state,
            TaskSnapshots snapshots,
            AudiencePreviewState eligibility,
            TaskVersions versions,
            TaskNotices noticeFactory,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.assignments = assignments;
        this.previews = previews;
        this.ledger = ledger;
        this.authority = authority;
        this.materials = materials;
        this.articles = articles;
        this.credits = credits;
        this.acceptance = acceptance;
        this.writes = new TransactionTemplate(transactionManager);
        this.writes.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.eligibility = eligibility;
        this.versions = versions;
        this.noticeFactory = noticeFactory;
        this.storage = storage;
        this.clock = clock;
    }

    public AudiencePreview preview(long taskId, PreviewAudienceCommand c, String tag, String key) {
        this.authority.authorize(TaskAction.PREVIEW, taskId, null);
        LearningTask t = state.task(taskId);
        long actor = this.authority.authorize(TaskAction.PREVIEW, taskId, null);
        var created = new java.util.concurrent.atomic.AtomicBoolean();
        var result = receipts.oncePreview(actor, taskId, key, c, () -> {
            created.set(true);
            versions.checkTask(tag, t);
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            var deadline = c.newAssignmentDeadline() == null ? null : TaskRules.precision(c.newAssignmentDeadline());
            boolean restore = Boolean.TRUE.equals(c.restoreUnstartedRevoked());
            purpose(t, c.purpose(), now, deadline, restore);
            AudienceRules.audience(c.audience());
            if (c.purpose() == PublicationPurpose.PUBLISH && !Objects.equals(storage.read(t.getAudience(), TaskAudience.class), c.audience())) {
                throw conflict("preview-stale");
            }
            var members = eligibility.classify(eligibility.resolve(actor, taskId, c.audience()), ledger.assignments(taskId), restore);
            LearningPreview p = new LearningPreview();
            p.setTaskId(taskId);
            p.setActorId(actor);
            p.setTaskRevision(t.getRevision());
            p.setTaskEtag(versions.currentTaskTag(t));
            p.setPurpose(c.purpose().name());
            p.setNewAssignmentDeadline(deadline);
            p.setRestoreUnstartedRevoked(restore);
            p.setAudience(storage.write(c.audience()));
            p.setAlreadyAssignedCount((int) members.stream().filter(m -> m.alreadyAssigned() && m.restoringAssignmentId() == null && "AVAILABLE".equals(m.availability())).count());
            p.setNewAssignmentCount((int) members.stream().filter(m -> !m.alreadyAssigned() && m.restoringAssignmentId() == null && "AVAILABLE".equals(m.availability())).count());
            p.setRecipients(storage.write(members));
            p.setDependencyVersion(this.authority.audienceVersion(actor, taskId));
            p.setCreatedAt(now);
            p.setExpiresAt(now.plusMinutes(5));
            previews.insert(p);
            return eligibility.previewDetail(p);
        }, () -> snapshots.taskDetail(t));
        // A receipt may be replayed after the task or disclosure scope changed.
        // Reuse its resource identity, not a stale applicable result.
        if (!created.get()) return eligibility.previewDetail(eligibility.readPreview(taskId, result.previewId(), actor));
        return result;
    }

    public AudiencePreview preview(long taskId, long previewId) {
        long actor = this.authority.authorize(TaskAction.PREVIEW, taskId, null);
        LearningTask t = state.task(taskId);
        LearningPreview p = eligibility.readPreview(taskId, previewId, actor);
        var result = eligibility.previewDetail(p);
        // Keep the existing dependency check on the task representation before returning the frozen preview.
        snapshots.taskDetail(t);
        return result;
    }

    public PreviewMemberPage previewMembers(long taskId, long previewId, int page, int size) {
        long actor = this.authority.authorize(TaskAction.PREVIEW, taskId, null);
        state.task(taskId);
        LearningPreview p = eligibility.readPreview(taskId, previewId, actor);
        if (page < 1 || size < 1 || size > 100) {
            throw invalid("page");
        }
        var members = storage.decodeMembers(p);
        return new PreviewMemberPage(members.stream().skip((long) (page - 1) * size).limit(size).toList(), page, size, members.size());
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PublicationResult apply(long taskId, ApplyPreviewCommand c, PublicationPurpose purpose, String tag, String key) {
        PublicationResult replay = writes.execute(status -> {
            long actor = this.authority.authorize(purpose == PublicationPurpose.PUBLISH ? TaskAction.PUBLISH : TaskAction.ADD, taskId, null);
            state.task(taskId);
            var stored = ledger.findRequest(receipts.request(actor, false, purpose == PublicationPurpose.PUBLISH ? "publishLearningTask" : "addLearningTaskAssignments", taskId, key, c));
            if (stored == null || stored.getResult() == null) return null;
            return applyWithin(taskId, c, purpose, tag, key);
        });
        if (replay != null) return replay;
        var requirements = writes.execute(status -> {
            this.authority.authorize(purpose == PublicationPurpose.PUBLISH ? TaskAction.PUBLISH : TaskAction.ADD, taskId, null);
            return storage.read(state.task(taskId).getRequirements(), TaskRequirements.class);
        });
        if (purpose == PublicationPurpose.PUBLISH) this.materials.preparePublicationCapabilities(requirements);
        return writes.execute(status -> applyWithin(taskId, c, purpose, tag, key));
    }

    private PublicationResult applyWithin(long taskId, ApplyPreviewCommand c, PublicationPurpose purpose, String tag, String key) {
        TaskAction action = purpose == PublicationPurpose.PUBLISH ? TaskAction.PUBLISH : TaskAction.ADD;
        this.authority.authorize(action, taskId, null);
        LearningTask t = state.task(taskId);
        long actor = this.authority.authorize(action, taskId, null);
        String op = purpose == PublicationPurpose.PUBLISH ? "publishLearningTask" : "addLearningTaskAssignments";
        return receipts.oncePublication(actor, false, op, taskId, key, c, () -> {
            versions.checkTask(tag, t);
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            var deadline = c.newAssignmentDeadline() == null ? null : TaskRules.precision(c.newAssignmentDeadline());
            boolean restore = Boolean.TRUE.equals(c.restoreUnstartedRevoked());
            purpose(t, purpose, now, deadline, restore);
            if (purpose == PublicationPurpose.ADD) {
                TaskText.reason(c.reason());
            }
            LearningPreview p = previews.lock(c.previewId());
            if (p == null || p.getTaskId() != taskId || p.getActorId() != actor) {
                throw missing();
            }
            if (!p.getPurpose().equals(purpose.name()) || !now.isBefore(p.getExpiresAt()) ||
                    !Objects.equals(p.getNewAssignmentDeadline(), deadline) || Boolean.TRUE.equals(p.getRestoreUnstartedRevoked()) != restore ||
                    !p.getTaskRevision().equals(t.getRevision()) || !Objects.equals(p.getTaskEtag(), versions.currentTaskTag(t))) {
                throw conflict("preview-stale");
            }
            TaskAudience audience = storage.read(p.getAudience(), TaskAudience.class);
            if (purpose == PublicationPurpose.PUBLISH && !Objects.equals(storage.read(t.getAudience(), TaskAudience.class), audience)) {
                throw conflict("preview-stale");
            }
            var members = storage.decodeMembers(p);
            if (!Objects.equals(p.getDependencyVersion(), this.authority.audienceVersion(actor, taskId)) || !eligibility.classify(eligibility.resolve(actor, taskId, audience), ledger.assignments(taskId), restore).equals(members))
                throw conflict("preview-stale");
            if (members.stream().anyMatch(m -> !"AVAILABLE".equals(m.availability())))
                throw conflict("resource-unavailable");
            if (purpose == PublicationPurpose.PUBLISH && t.getArticleId() != null) {
                this.articles.article(actor, t.getArticleId());
            }
            var credit = storage.credit(t);
            if (credit != null) {
                if (members.stream().anyMatch(member -> !"PERSON".equals(member.subject().type())))
                    throw invalid("audience/accounts");
                if (purpose == PublicationPurpose.PUBLISH)
                    this.credits.validateCredit(actor, taskId, storage.read(t.getManagementTarget(), UnifiedModels.Target.class), credit);
            }
            TaskDefinition.validate(snapshots.definition(t), now, purpose == PublicationPurpose.PUBLISH);
            this.materials.publicationCapabilities(storage.read(t.getRequirements(), TaskRequirements.class));
            var carried = purpose == PublicationPurpose.PUBLISH ? eligibleCarryForward(t, actor, members) : java.util.Map.<String, LearningAssignment>of();
            List<LearningAssignment> existing = ledger.assignments(taskId);
            Set<String> assigned = new HashSet<>();
            existing.forEach(a -> assigned.add(TaskRules.subject(a).key()));
            List<TaskNotice> notices = new ArrayList<>();
            int skipped = 0;
            for (var member : members) {
                if (member.restoringAssignmentId() != null) {
                    var restored = state.assignment(taskId, member.restoringAssignmentId());
                    restored.setAllocationStatus(AllocationStatus.ACTIVE.name());
                    restored.setRevokedAt(null);
                    restored.setRevokedBy(null);
                    restored.setRevocationReason(null);
                    restored.setPersonalFirstDeadline(deadline);
                    state.saveAssignment(restored);
                    ledger.audit(taskId, restored.getId(), actor, "restoreLearningTaskAssignment", c.reason(),
                            "REVOKED", "ACTIVE", false, now);
                    notices.add(noticeFactory.notice(t, restored, "ASSIGNMENT_ADDED",
                            restored.getId() + ":RESTORED:" + restored.getRevision(), null));
                    continue;
                }
                if (assigned.contains(member.subject().key())) {
                    skipped++;
                    continue;
                }
                LearningAssignment a = new LearningAssignment();
                a.setTaskId(taskId);
                a.setSubjectType(member.subject().type());
                a.setPersonId(member.subject().personId());
                a.setUserId("ACCOUNT".equals(member.subject().type()) ? Long.parseLong(member.subject().userId()) : null);
                a.setAllocationStatus(AllocationStatus.ACTIVE.name());
                a.setProgress(AssignmentProgress.NOT_STARTED.name());
                a.setRevision(1L);
                a.setAssignedAt(now);
                a.setAssignedBy(actor);
                a.setPersonalFirstDeadline(deadline);
                var source = carried.get(member.subject().key());
                if (source != null) {
                    a.setCarriedForwardFromAssignmentId(source.getId());
                    a.setProgress(AssignmentProgress.COMPLETED.name());
                    a.setCompletedAt(source.getCompletedAt());
                }
                assignments.insert(a);
                notices.add(noticeFactory.notice(t, a, purpose == PublicationPurpose.PUBLISH ? "ASSIGNED" : "ASSIGNMENT_ADDED",
                        a.getId() + ":" + (purpose == PublicationPurpose.PUBLISH ? "ASSIGNED" : "ADDED"), null));
            }
            if (notices.isEmpty()) {
                throw conflict("no-recipients");
            }
            if (purpose == PublicationPurpose.PUBLISH) {
                t.setStatus(TaskStatus.PUBLISHED.name());
                t.setPublishedAt(now);
            }
            state.saveTask(t, now);
            ledger.audit(taskId, null, actor, op, c.reason(), purpose == PublicationPurpose.PUBLISH ? "DRAFT" : "PUBLISHED", "PUBLISHED", false, now);
            this.acceptance.accept(notices.stream().filter(Objects::nonNull).toList());
            this.acceptance.reconcile(taskId, now);
            return new PublicationResult(snapshots.taskDetail(t), notices.size(), skipped);
        });
    }

    private void purpose(LearningTask t, PublicationPurpose purpose, LocalDateTime now, LocalDateTime deadline, boolean restore) {
        if (purpose == null) {
            throw invalid("purpose");
        }
        if (purpose == PublicationPurpose.PUBLISH) {
            if (deadline != null || restore) throw invalid("purpose");
            if (!TaskStatus.DRAFT.name().equals(t.getStatus())) {
                throw conflict("state-conflict");
            }
        } else {
            TaskRules.published(t);
            if (deadline != null && !now.isBefore(deadline)) throw invalid("newAssignmentDeadline");
            if (deadline == null && !now.isBefore(t.getFirstDeadline())) throw invalid("newAssignmentDeadline");
        }
    }

    private java.util.Map<String, LearningAssignment> eligibleCarryForward(LearningTask task, long actor, List<PreviewMember> members) {
        if (task.getReplacesTaskId() == null) return java.util.Map.of();
        var previous = state.task(task.getReplacesTaskId());
        if ("DRAFT".equals(previous.getStatus())) throw conflict("resource-unavailable");
        this.authority.validateReplacement(actor, storage.read(task.getManagementTarget(), UnifiedModels.Target.class), previous.getId(), true);
        var selected = new java.util.HashSet<>(task.getCarriedAssignmentIds() == null ? List.<Long>of() : storage.ids(task.getCarriedAssignmentIds()));
        var recipients = members.stream().map(m -> m.subject().key()).collect(java.util.stream.Collectors.toSet());
        var carried = new java.util.HashMap<String, LearningAssignment>();
        for (var source : ledger.assignments(previous.getId())) {
            if (!selected.remove(source.getId())) continue;
            var subject = TaskRules.subject(source).key();
            if (!AssignmentProgress.COMPLETED.name().equals(source.getProgress()) || source.getCompletedAt() == null || !recipients.contains(subject))
                throw conflict("resource-unavailable");
            carried.put(subject, source);
        }
        if (!selected.isEmpty()) throw conflict("resource-unavailable");
        return carried;
    }
}
