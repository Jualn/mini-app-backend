package cn.jualn.miniapp.module.learningtask.service.state;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import java.time.Clock;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/** Strong conditional writes include dynamic article and responsibility state. */
@Service
public class TaskVersions {
    private final LearningTaskProviders providers;
    private final TaskSnapshots snapshots;
    private final Clock clock;

    public TaskVersions(
            LearningTaskProviders providers,
            TaskSnapshots snapshots,
            @Qualifier("applicationClock") Clock clock) {
        this.providers = providers;
        this.snapshots = snapshots;
        this.clock = clock;
    }

    private String taskResource(LearningTask task) {
        String availability = task.getArticleId() == null ? null :
                (providers.publiclyVisibleArticles(Set.of(task.getArticleId())).contains(task.getArticleId()) ? "AVAILABLE" : "UNAVAILABLE");
        return LearningTaskEtags.resource(task.getArticleId(), availability);
    }

    public String currentTaskTag(LearningTask task) {
        return StrongEtag.of(taskResource(task), task.getId(), task.getRevision());
    }

    public void checkTask(String tag, LearningTask task) {
        StrongEtag.requireStrict(tag, taskResource(task), task.getId(), task.getRevision());
    }

    public void checkAssignment(String tag, LearningTask task, LearningAssignment assignment) {
        var current = snapshots.result(task, assignment, null, null, TaskRules.precision(PlatformTime.businessNow(clock)));
        StrongEtag.requireStrict(tag, LearningTaskEtags.assignmentResource(current.task(), current.assignment()), assignment.getId(), assignment.getRevision());
    }
}
