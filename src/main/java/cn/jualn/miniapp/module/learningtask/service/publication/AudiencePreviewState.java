package cn.jualn.miniapp.module.learningtask.service.publication;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningPreview;
import cn.jualn.miniapp.module.learningtask.mapper.LearningPreviewMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AudiencePreview;
import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRecipient;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.TaskRecipients;
import cn.jualn.miniapp.module.learningtask.service.audience.TaskAudienceResolution;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

/** Read frozen recipients and recompute applicability against current dependencies. */
@Service
public class AudiencePreviewState {
    private final LearningPreviewMapper previews;
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final TaskAudienceResolution audienceResolution;
    private final TaskRecipients recipients;
    private final LockedTaskState state;
    private final TaskVersions versions;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public AudiencePreviewState(
            LearningPreviewMapper previews,
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority, TaskAudienceResolution audienceResolution, TaskRecipients recipients,
            LockedTaskState state,
            TaskVersions versions,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.previews = previews;
        this.ledger = ledger;
        this.authority = authority;
        this.audienceResolution = audienceResolution;
        this.recipients = recipients;
        this.state = state;
        this.versions = versions;
        this.storage = storage;
        this.clock = clock;
    }

    public LearningPreview readPreview(long taskId, long previewId, long actor) {
        LearningPreview p = previews.lock(previewId);
        if (p == null || p.getTaskId() != taskId || p.getActorId() != actor) throw missing();
        this.authority.authorize(TaskAction.PREVIEW, taskId, null);
        return p;
    }

    public List<TaskRecipient> resolve(long actor, long taskId, TaskAudience audience) {
        var result = this.audienceResolution.resolve(actor, taskId, audience);
        if (result == null || result.stream().anyMatch(r -> r == null || r.subject() == null || r.availability() == null))
            throw unavailable(Dependency.PERSON_RESOLVER);
        return result.stream().sorted(java.util.Comparator.comparing(r -> r.subject().key())).toList();
    }

    public List<PreviewMember> classify(List<TaskRecipient> recipients, List<LearningAssignment> assignments, boolean restore) {
        var existing = assignments.stream().collect(java.util.stream.Collectors.toMap(a -> TaskRules.subject(a).key(), a -> a));
        var all = new ArrayList<TaskRecipient>(recipients);
        for (var assignment : assignments)
            if (recipients.stream().noneMatch(r -> r.subject().equals(TaskRules.subject(assignment))))
                all.add(this.recipients.recipient(TaskRules.subject(assignment)));
        return recipients.stream().map(r -> {
            var assignment = existing.get(r.subject().key());
            boolean assigned = assignment != null;
            Long restoring = restore && assigned && !TaskRules.active(assignment)
                    && assignment.getConfirmedAt() == null && assignment.getFirstSubmittedAt() == null
                    && assignment.getCompletedAt() == null && assignment.getLatestSubmissionId() == null
                    ? assignment.getId() : null;
            boolean duplicate = (!assigned || restoring != null) && r.deliveryUserId() != null && all.stream().anyMatch(other -> !other.subject().type().equals(r.subject().type()) && r.deliveryUserId().equals(other.deliveryUserId()));
            return new PreviewMember(r.subject(), duplicate ? "DUPLICATE_RESPONSIBILITY" : r.availability(), r.deliveryUserId(), r.bindingId(), assigned, restoring);
        }).toList();
    }

    public AudiencePreview previewDetail(LearningPreview preview) {
        var members = storage.decodeMembers(preview);
        int blocked = (int) members.stream().filter(m -> !"AVAILABLE".equals(m.availability())).count();
        var current = state.task(preview.getTaskId());
        boolean applicable = TaskRules.precision(PlatformTime.businessNow(clock)).isBefore(preview.getExpiresAt()) && Objects.equals(preview.getTaskRevision(), current.getRevision())
                && Objects.equals(preview.getTaskEtag(), versions.currentTaskTag(current));
        if (applicable) {
            try {
                applicable = Objects.equals(preview.getDependencyVersion(), this.authority.audienceVersion(preview.getActorId(), preview.getTaskId()))
                        && members.equals(classify(resolve(preview.getActorId(), preview.getTaskId(), storage.read(preview.getAudience(), TaskAudience.class)), ledger.assignments(preview.getTaskId()), Boolean.TRUE.equals(preview.getRestoreUnstartedRevoked())));
            } catch (cn.jualn.miniapp.common.exception.ContractProblemException failure) {
                if (failure.getStatus() == org.springframework.http.HttpStatus.FORBIDDEN) throw failure;
                if (failure.getStatus().is5xxServerError() && !"PERSON_RESOLVER".equals(failure.getMessage()))
                    throw failure;
                applicable = false;
            }
        }
        if (applicable) applicable = "PUBLISH".equals(preview.getPurpose()) ? "DRAFT".equals(current.getStatus()) :
                "PUBLISHED".equals(current.getStatus()) && TaskRules.precision(PlatformTime.businessNow(clock)).isBefore(preview.getNewAssignmentDeadline() == null ? current.getFirstDeadline() : preview.getNewAssignmentDeadline());
        int assigned = (int) members.stream().filter(m -> m.alreadyAssigned() && m.restoringAssignmentId() == null && "AVAILABLE".equals(m.availability())).count();
        int fresh = (int) members.stream().filter(m -> !m.alreadyAssigned() && m.restoringAssignmentId() == null && "AVAILABLE".equals(m.availability())).count();
        return new AudiencePreview(preview.getId(), preview.getTaskId(), PublicationPurpose.valueOf(preview.getPurpose()), members, fresh, assigned, preview.getCreatedAt(), preview.getExpiresAt(), blocked, applicable);
    }
}
