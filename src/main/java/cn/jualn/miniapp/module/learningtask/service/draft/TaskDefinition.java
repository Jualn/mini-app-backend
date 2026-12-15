package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.service.audience.AudienceRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskText;
import java.time.LocalDateTime;
import java.util.HashSet;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

/** The same configuration invariants hold when saving and publishing. */
public final class TaskDefinition {
    private TaskDefinition() {}

    public static void validate(SaveDraftCommand c, LocalDateTime now, boolean future) {
        if (c == null || c.title() == null || TaskText.blank(c.title()) || TaskText.length(c.title()) > 120) {
            throw invalid("title");
        }
        if (c.description() == null || TaskText.length(c.description()) > 10000) {
            throw invalid("description");
        }
        if (c.firstDeadline() == null || (future && !TaskRules.precision(c.firstDeadline()).isAfter(now))) {
            throw invalid("firstDeadline");
        }
        if (c.articleId() != null && c.articleId() <= 0) {
            throw invalid("articleId");
        }
        if (c.carriedAssignmentIds() != null && !c.carriedAssignmentIds().isEmpty() && c.replacesTaskId() == null)
            throw invalid("carriedAssignmentIds");
        TaskRequirements r = c.requirements();
        if (c.credit() != null && (!c.reviewRequired() || c.audience() != null && !c.audience().accountUserIds().isEmpty()))
            throw invalid("credit");
        if (r == null || r.minimumTextLength() < 0 || r.minimumTextLength() > 10000 || r.minimumFiles() < 0 || r.maximumFiles() > 9 ||
                r.minimumFiles() > r.maximumFiles() || r.maximumFiles() < 0 ||
                (!r.confirmationRequired() && r.minimumTextLength() == 0 && r.minimumFiles() == 0) ||
                (r.maximumFiles() == 0) != r.allowedFileKinds().isEmpty() ||
                new HashSet<>(r.allowedFileKinds()).size() != r.allowedFileKinds().size() ||
                (r.confirmationOnly() && c.reviewRequired())) {
            throw invalid("requirements");
        }
        if (c.audience() != null) {
            AudienceRules.audience(c.audience());
        }
    }
}
