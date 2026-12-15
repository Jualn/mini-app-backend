package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskMapper;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskText;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

/** Scoped task detail and administration search. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskQueries {
    private final LearningTaskMapper tasks;
    private final TaskAuthority authority;
    private final TaskArticles articles;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final Clock clock;

    public LearningTaskQueries(
            LearningTaskMapper tasks,
            TaskAuthority authority, TaskArticles articles,
            LockedTaskState state,
            TaskSnapshots snapshots,
            @Qualifier("applicationClock") Clock clock) {
        this.tasks = tasks;
        this.authority = authority;
        this.articles = articles;
        this.state = state;
        this.snapshots = snapshots;
        this.clock = clock;
    }

    public TaskDetail get(long taskId) {
        this.authority.authorize(TaskAction.READ, taskId, null);
        LearningTask t = state.task(taskId);
        return snapshots.result(t, null, null, null, TaskRules.precision(PlatformTime.businessNow(clock))).task();
    }

    public AdminTaskPage listAdmin(AdminTaskQuery query) {
        this.authority.authorize(TaskAction.READ, null, null);
        if (query == null || query.page() < 1 || query.pageSize() < 1 || query.pageSize() > 100 ||
                (query.q() != null && TaskText.length(query.q()) > 200)) {
            throw invalid("query");
        }
        var scope = this.authority.readableTasks();
        if (scope == null) {
            throw unavailable(Dependency.AUTHORIZATION);
        }
        List<LearningTask> rows = tasks.adminPage(query, scope, ((long) query.page() - 1) * query.pageSize());
        long count = tasks.adminCount(query, scope);
        Set<Long> articleIds = new HashSet<>();
        for (var row : rows) {
            if (row.getArticleId() != null) {
                articleIds.add(row.getArticleId());
            }
        }
        Set<Long> visible = this.articles.publiclyVisibleArticles(Set.copyOf(articleIds));
        return new AdminTaskPage(rows.stream().map(row -> snapshots.taskDetail(row, visible)).toList(), query.page(), query.pageSize(), count);
    }
}
