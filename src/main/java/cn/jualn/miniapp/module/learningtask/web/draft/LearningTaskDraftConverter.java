package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.module.learningtask.model.MaterialFileKind;
import cn.jualn.miniapp.module.learningtask.model.OrganizationSelection;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.service.draft.AdminTaskPage;
import cn.jualn.miniapp.module.learningtask.service.draft.EditTaskCommand;
import cn.jualn.miniapp.module.learningtask.service.draft.SaveDraftCommand;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import cn.jualn.miniapp.module.learningtask.web.audience.AudienceSelectionMapper;
import java.util.List;
import org.springframework.stereotype.Component;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;

@Component
public class LearningTaskDraftConverter {

    public SaveDraftCommand create(LearningTaskDraftRequest.Create request) {
        return new SaveDraftCommand(request.title(), request.description(), articleId(request.articleId()),
                requirements(request.requirements()), request.reviewRequired(), TaskHttpValues.local(request.firstDeadline()), AudienceSelectionMapper.audience(request.audience()), request.managementTarget(), !Boolean.FALSE.equals(request.allowSupplement()), request.credit(), request.replacesTaskId() == null ? null : TaskHttpValues.taskId(request.replacesTaskId()), carried(request.carriedAssignmentIds()));
    }

    public EditTaskCommand edit(LearningTaskDraftRequest.Edit request) {
        return new EditTaskCommand(request.title(), request.description(), request.articlePresent(), articleId(request.articleId()),
                request.requirements() == null ? null : requirements(request.requirements()), request.reviewRequired(),
                TaskHttpValues.local(request.firstDeadline()), AudienceSelectionMapper.audience(request.audience()), request.allowSupplement(), request.creditPresent(), request.credit(), carried(request.carriedAssignmentIds()));
    }

    public AdminTaskResponse detail(TaskDetail task) {
        var rules = task.requirements();
        var requirements = new AdminTaskResponse.Requirements(rules.confirmationRequired(), rules.minimumTextLength(),
                rules.minimumFiles(), rules.maximumFiles(), rules.allowedFileKinds().stream().map(Enum::name).toList());
        return new AdminTaskResponse(Long.toString(task.taskId()), task.title(), task.description(), task.status().name(),
                task.articleId() == null ? null : new AdminTaskResponse.Article(Long.toString(task.articleId()), task.articleAvailability()),
                requirements, task.reviewRequired(), TaskHttpValues.wire(task.firstDeadline()), task.deadlineRevision(), audienceVO(task.audience()),
                TaskHttpValues.wire(task.createdAt()), TaskHttpValues.wire(task.updatedAt()), Long.toString(task.createdBy()), TaskHttpValues.wire(task.publishedAt()),
                TaskHttpValues.wire(task.closedAt()), TaskHttpValues.wire(task.cancelledAt()), task.cancelledBy() == null ? null : task.cancelledBy().toString(), task.cancellationReason(), task.managementTarget(),
                String.valueOf(task.configurationVersion() == null ? 1 : task.configurationVersion()), !Boolean.FALSE.equals(task.allowSupplement()), task.credit(), task.replacesTaskId() == null ? null : task.replacesTaskId().toString(),
                task.carriedAssignmentIds() == null ? null : task.carriedAssignmentIds().stream().map(Object::toString).toList());
    }

    public AdminTaskPageResponse page(AdminTaskPage result) {
        return new AdminTaskPageResponse(result.items().stream().map(this::detail).toList(), result.page(), result.pageSize(), result.totalItems());
    }

    private List<Long> carried(List<String> values) {
        return values == null ? null : values.stream().map(TaskHttpValues::taskId).toList();
    }

    private Long articleId(String value) {
        if (value == null) {
            return null;
        }
        try {
            long id = Long.parseLong(value);
            if (id <= 0 || !Long.toString(id).equals(value)) {
                throw conflict("resource-unavailable");
            }
            return id;
        } catch (NumberFormatException unknownReference) {
            throw conflict("resource-unavailable");
        }
    }

    private TaskRequirements requirements(LearningTaskDraftRequest.Requirements r) {
        return new TaskRequirements(r.confirmationRequired(), r.minimumTextLength(), r.minimumFiles(), r.maximumFiles(),
                r.allowedFileKinds().stream().map(MaterialFileKind::valueOf).toList());
    }

    private AdminTaskResponse.Audience audienceVO(TaskAudience value) {
        if (value == null) return null;
        var filters = value.filters().stream().map(f -> new AdminTaskResponse.Filter(optional(f.organizationIds()), optional(f.identityIds()), optional(f.developmentStageIds()),
                optional(f.cohortIds()),optional(f.admissionYears()),optional(f.excludedAdmissionYears()))).toList();
        boolean persons = !value.personIds().isEmpty() || !value.filters().isEmpty() || value.authorizedScopeId() != null;
        return new AdminTaskResponse.Audience(persons ? new AdminTaskResponse.Persons(optional(value.personIds()), optional(filters), value.authorizedScopeId(),
                optional(value.organizationSelections().stream().map(g -> new AdminTaskResponse.OrganizationSelection(g.organizationId(), g.personIds())).toList())) : null,
                value.accountUserIds().isEmpty() ? null : new AdminTaskResponse.Accounts(value.accountUserIds()));
    }

    private <T> List<T> optional(List<T> value) {
        return value.isEmpty() ? null : value;
    }

}
