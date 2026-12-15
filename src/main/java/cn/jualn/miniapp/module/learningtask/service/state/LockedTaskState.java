package cn.jualn.miniapp.module.learningtask.service.state;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningAssignmentMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskMapper;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

/** Acquire parent before children. Update revisions on the same locked rows. */
@Service
public class LockedTaskState {
    private final LearningTaskMapper tasks;
    private final LearningAssignmentMapper assignments;

    public LockedTaskState(
            LearningTaskMapper tasks,
            LearningAssignmentMapper assignments) {
        this.tasks = tasks;
        this.assignments = assignments;
    }

    public LearningTask task(long id) {
        LearningTask t = tasks.lock(id);
        if (t == null) {
            throw missing();
        }
        return t;
    }

    public LearningAssignment assignment(long taskId, long id) {
        LearningAssignment a = assignments.lock(id);
        if (a == null || a.getTaskId() != taskId) {
            throw missing();
        }
        return a;
    }

    public void saveTask(LearningTask t, LocalDateTime now) {
        t.setRevision(t.getRevision() + 1);
        t.setUpdatedAt(now);
        if (tasks.saveLocked(t) != 1) {
            throw conflict("state-conflict");
        }
    }

    public void saveAssignment(LearningAssignment a) {
        a.setRevision(a.getRevision() + 1);
        if (assignments.saveLocked(a) != 1) {
            throw conflict("state-conflict");
        }
    }
}
