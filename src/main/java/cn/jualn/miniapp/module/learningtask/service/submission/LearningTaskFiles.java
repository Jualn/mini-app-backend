package cn.jualn.miniapp.module.learningtask.service.submission;

import cn.jualn.miniapp.module.media.api.points.PointMaterial.*;

import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentContext;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService.Resource;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.*;

/**
 * Fresh responsibility/review authority around Media operations. No task locks during cloud IO.
 */
@Service
public class LearningTaskFiles {
    public void entry(boolean admin, boolean capabilities, boolean write) {
        this.authority.authorize(admin ? (capabilities ? TaskAction.EDIT : TaskAction.REVIEW_READ) : (write ? TaskAction.SUBMIT : TaskAction.MY_READ), null, null);
    }

    private final LearningSubmissionReads tasks;
    private final LearningAssignmentReads assignments;
    private final LearningAssignmentQueries queries;
    private final TaskAuthority authority;
    private final LearningMaterialService materials;
    private final LearningTaskAuthorizationPolicy authorization;
    private final LearningTaskScopePolicy scopes;
    private final TransactionTemplate tx;

    public LearningTaskFiles(LearningSubmissionReads tasks, LearningAssignmentReads assignments, LearningAssignmentQueries queries, TaskAuthority authority, LearningMaterialService materials,
                             LearningTaskAuthorizationPolicy authorization, LearningTaskScopePolicy scopes, PlatformTransactionManager manager) {
        this.tasks = tasks;
        this.assignments = assignments;
        this.queries = queries;
        this.authority = authority;
        this.materials = materials;
        this.authorization = authorization;
        this.scopes = scopes;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    public LearningMaterialService.Capabilities capabilities(Long task, String type, String org) {
        tx.executeWithoutResult(s -> {
            long actor = authorization.authorize(TaskAction.EDIT, task, null);
            scopes.optionTarget(actor, task, type, org);
            scopes.finish(actor, false);
        });
        var result = materials.capabilities();
        tx.executeWithoutResult(s -> {
            long actor = authorization.authorize(TaskAction.EDIT, task, null);
            scopes.optionTarget(actor, task, type, org);
            scopes.finish(actor, false);
        });
        return result;
    }

    public Credentials upload(long assignment, List<Declaration> declarations, String key) {
        long actor = this.authority.authorize(TaskAction.SUBMIT, null, null);
        tx.executeWithoutResult(s -> own(actor, assignment));
        Runnable writable = () -> {
            var current = writable(actor, assignment);
            if (declarations == null || declarations.size() > current.task().requirements().maximumFiles() || declarations.stream().anyMatch(d -> d == null || current.task().requirements().allowedFileKinds().stream().noneMatch(k -> k.name().equals(d.kind()))))
                throw invalid("files");
        };
        return materials.upload(actor, assignment, declarations, key, () -> own(actor, assignment), writable);
    }

    public LearningMaterialService.File register(long assignment, String upload, int index, String key) {
        long actor = this.authority.authorize(TaskAction.SUBMIT, null, null);
        return materials.register(actor, assignment, upload, index, key, () -> own(actor, assignment), () -> writable(actor, assignment));
    }

    public LearningMaterialService.File metadata(long assignment, long file) {
        return tx.execute(s -> {
            var row = readable(assignment, file, false);
            return materials.metadata(row, candidateAllowed(assignment, row));
        });
    }

    public record AccessView(String url, String expiresAt, String kind, String contentType, int sizeBytes) {
        @Override
        public String toString() {
            return "LearningTaskFileAccess[redacted]";
        }
    }

    public AccessView access(Long assignment, long file, boolean admin) {
        var row = tx.execute(s -> readable(assignment, file, admin));
        var access = materials.access(row.retainedKey());
        tx.executeWithoutResult(s -> readable(assignment, file, admin));
        return new AccessView(access.url(), access.expiresAt().atOffset(java.time.ZoneOffset.UTC).format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                row.kind(), row.contentType(), row.sizeBytes());
    }

    private Resource readable(Long assignment, long file, boolean admin) {
        this.authority.authorize(admin ? TaskAction.REVIEW_READ : TaskAction.MY_READ, null, null);
        if (admin) {
            var reference = materials.reference(file);
            if (reference.submissionId() == null) throw missing();
            var result = tasks.adminSubmission(reference.submissionId());
            var row = materials.row(file);
            if (result.assignment().assignmentId() != row.assignmentId() || !result.submission().fileIds().contains(file))
                throw missing();
            materials.metadata(row, false);
            return row;
        } else {
            long actor = this.authority.authorize(TaskAction.MY_READ, null, null);
            own(actor, assignment);
            var row = materials.row(file);
            if (assignment.longValue() != row.assignmentId()) throw missing();
            if (row.submissionId() != null) {
                var result = tasks.ownSubmission(queries.ownTask(assignment), assignment, row.submissionId());
                if (!result.submission().fileIds().contains(file)) throw missing();
            }
            materials.metadata(row, candidateAllowed(assignment, row));
            return row;
        }
    }

    private boolean candidateAllowed(long assignment, Resource row) {
        if (row.submissionId() != null) return false;
        long actor = this.authority.authorize(TaskAction.MY_READ, null, null);
        var current = own(actor, assignment);
        return row.ownerUserId() == actor && current.task().status() == TaskStatus.PUBLISHED && current.assignment().allocationStatus() == AllocationStatus.ACTIVE;
    }

    private AssignmentContext own(long actor, long assignment) {
        long task = queries.ownTask(assignment);
        var result = assignments.mine(task, assignment);
        this.authority.finish(actor, true);
        return result;
    }

    private AssignmentContext writable(long actor, long assignment) {
        var result = own(actor, assignment);
        if (result.task().status() != TaskStatus.PUBLISHED || result.assignment().allocationStatus() != AllocationStatus.ACTIVE ||
                !Set.of("NOT_STARTED", "RESUBMISSION_REQUIRED").contains(result.assignment().displayStatus()) || result.task().requirements().maximumFiles() == 0)
            throw conflict("submission-not-open");
        if (cn.jualn.miniapp.common.web.MobileWebRequest.active() && !result.task().reviewRequired())
            throw conflict("learning-web-review-required");
        return result;
    }
}
