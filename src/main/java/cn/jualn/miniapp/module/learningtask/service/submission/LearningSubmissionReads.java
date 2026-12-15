package cn.jualn.miniapp.module.learningtask.service.submission;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningSubmissionMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.SubmissionDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.service.access.AssignmentOwnership;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

/** Read immutable attempts under assignment ownership or current review permission. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningSubmissionReads {
    private final LearningSubmissionMapper submissions;
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final AssignmentOwnership ownership;
    private final Clock clock;

    public LearningSubmissionReads(
            LearningSubmissionMapper submissions,
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority,
            LockedTaskState state,
            TaskSnapshots snapshots,
            AssignmentOwnership ownership,
            @Qualifier("applicationClock") Clock clock) {
        this.submissions = submissions;
        this.ledger = ledger;
        this.authority = authority;
        this.state = state;
        this.snapshots = snapshots;
        this.ownership = ownership;
        this.clock = clock;
    }

    public List<SubmissionDetail> history(long taskId, long assignmentId) {
        this.authority.authorize(TaskAction.MY_READ, taskId, null);
        state.task(taskId);
        LearningAssignment a = state.assignment(taskId, assignmentId);
        ownership.owner(TaskAction.MY_READ, taskId, a);
        return ledger.history(assignmentId).stream().map(snapshots::submissionDetail).toList();
    }

    public SubmissionView ownSubmission(long taskId, long assignmentId, long submissionId) {
        this.authority.authorize(TaskAction.MY_READ, taskId, null);
        LearningTask t = state.task(taskId);
        LearningAssignment a = state.assignment(taskId, assignmentId);
        ownership.owner(TaskAction.MY_READ, taskId, a);
        LearningSubmission s = submissions.lock(submissionId);
        if (s == null || s.getTaskId() != taskId || s.getAssignmentId() != assignmentId) {
            throw missing();
        }
        var fact = snapshots.result(t, a, s, null, TaskRules.precision(PlatformTime.businessNow(clock)));
        return new SubmissionView(fact.task(), fact.assignment(), fact.submission());
    }

    public SubmissionView adminSubmission(long submissionId) {
        this.authority.authorize(TaskAction.REVIEW_READ, null, null);
        LearningSubmission link = submissions.selectById(submissionId);
        if (link == null) {
            throw missing();
        }
        LearningTask t = state.task(link.getTaskId());
        LearningAssignment a = state.assignment(t.getId(), link.getAssignmentId());
        this.authority.authorize(TaskAction.REVIEW_READ, t.getId(), a.getUserId());
        LearningSubmission s = submissions.lock(submissionId);
        if (s == null || !Objects.equals(s.getTaskId(), t.getId()) || !Objects.equals(s.getAssignmentId(), a.getId())) {
            throw missing();
        }
        var fact = snapshots.result(t, a, s, null, TaskRules.precision(PlatformTime.businessNow(clock)));
        return new SubmissionView(fact.task(), fact.assignment(), fact.submission());
    }

    public record SubmissionView(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission) {}
}
