package cn.jualn.miniapp.module.learningtask.service.assignment;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.service.access.AssignmentOwnership;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Locked reads for the administrator and the current subject. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningAssignmentReads {
    private final TaskAuthority authority;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final AssignmentOwnership ownership;
    private final Clock clock;

    public LearningAssignmentReads(
            TaskAuthority authority,
            LockedTaskState state,
            TaskSnapshots snapshots,
            AssignmentOwnership ownership,
            @Qualifier("applicationClock") Clock clock) {
        this.authority = authority;
        this.state = state;
        this.snapshots = snapshots;
        this.ownership = ownership;
        this.clock = clock;
    }

    public AssignmentView adminAssignment(long taskId, long assignmentId) {
        this.authority.authorize(TaskAction.ASSIGNMENT_READ, taskId, null);
        LearningTask t = state.task(taskId);
        LearningAssignment a = state.assignment(taskId, assignmentId);
        this.authority.authorize(TaskAction.ASSIGNMENT_READ, taskId, a.getUserId());
        var fact = snapshots.result(t, a, null, null, TaskRules.precision(PlatformTime.businessNow(clock)));
        return new AssignmentView(fact.task(), fact.assignment());
    }

    public AssignmentView mine(long taskId, long assignmentId) {
        this.authority.authorize(TaskAction.MY_READ, taskId, null);
        LearningTask t = state.task(taskId);
        LearningAssignment a = state.assignment(taskId, assignmentId);
        ownership.owner(TaskAction.MY_READ, taskId, a);
        var fact = snapshots.result(t, a, null, null, TaskRules.precision(PlatformTime.businessNow(clock)));
        return new AssignmentView(fact.task(), fact.assignment());
    }

    public record AssignmentView(TaskDetail task, AssignmentDetail assignment) {}
}
