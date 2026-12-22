package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper;
import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentContext;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskAssignments;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions.Display;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions.Organization;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskLifecycle;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskPublication;
import cn.jualn.miniapp.module.learningtask.service.publication.PreviewMemberPage;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningAssignmentController;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningAssignmentConverter;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import cn.jualn.miniapp.module.learningtask.web.publication.LearningPublicationConverter;
import cn.jualn.miniapp.module.learningtask.web.publication.LearningTaskPublicationController;
import cn.jualn.miniapp.module.person.service.access.LearningRecipientReader;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LearningTaskRecipientDisplayTest {
    @Test
    void assignmentPageContainsMappedRecipientDisplay() throws Exception {
        var tasks = mock(LearningAssignmentReads.class);
        var providers = mock(TestTaskPorts.class);
        var mapper = mock(LearningTaskSliceMapper.class);
        var displays = mock(LearningTaskRecipientDisplays.class);
        var subject = AssignmentSubject.person("person-1");
        var assignment = assignment(subject);
        var display = new Display("张三", List.of(new Organization("org-1", "第一党支部")), null);
        when(providers.authorize(TaskAction.READ, 1L, null)).thenReturn(9L);
        when(mapper.page(1L, null, null, null, 0L, 20)).thenReturn(List.of(7L));
        when(tasks.adminAssignment(1L, 7L)).thenReturn(new AssignmentContext(null, assignment));
        when(displays.assignments(9L, 1L, List.of(subject))).thenReturn(Map.of(subject.key(), display));
        var drafts = new LearningTaskDraftConverter();
        var queries = new LearningAssignmentQueries(tasks, providers, mapper, mock(LearningTaskLedgerMapper.class),
                mock(LearningTaskQueries.class), displays,
                Clock.fixed(Instant.parse("2026-11-26T00:00:00Z"), ZoneOffset.UTC));

        var body = new ObjectMapper().readTree(new ObjectMapper().writeValueAsString(
                new LearningAssignmentConverter(drafts).assignments(queries.assignments(1L, 1, 20, null, null, null))));

        assertEquals("张三", body.path("items").path(0).path("recipientDisplay").path("displayName").asText());
        assertEquals("第一党支部", body.path("items").path(0).path("recipientDisplay")
                .path("organizations").path(0).path("displayName").asText());
        assertEquals("org-1", body.path("items").path(0).path("recipientDisplay")
                .path("organizations").path(0).path("organizationId").asText());
    }

    @Test
    void assignmentDetailContainsMappedRecipientDisplay() throws Exception {
        var tasks = mock(LearningAssignmentReads.class);
        var providers = mock(TestTaskPorts.class);
        var displays = mock(LearningTaskRecipientDisplays.class);
        var subject = AssignmentSubject.person("person-1");
        var assignment = assignment(subject);
        when(tasks.adminAssignment(1L, 7L)).thenReturn(new AssignmentContext(task(), assignment));
        when(providers.authorize(any(), any(), any())).thenReturn(9L);
        when(displays.assignments(9L, 1L, List.of(subject)))
                .thenReturn(Map.of(subject.key(), new Display("张三", List.of(new Organization("org-1", "第一党支部")), null)));
        var drafts = new LearningTaskDraftConverter();
        var mvc = MockMvcBuilders.standaloneSetup(new LearningAssignmentController(tasks, mock(LearningTaskAssignments.class), mock(LearningAssignmentQueries.class),
                providers, new LearningAssignmentConverter(drafts), displays)).build();

        var response = mvc.perform(get("/v1/admin/learning-tasks/1/assignments/7").accept("application/json"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var body = new ObjectMapper().readTree(response);
        assertEquals("张三", body.path("recipientDisplay").path("displayName").asText(), response);
        assertEquals("第一党支部", body.path("recipientDisplay").path("organizations").path(0).path("displayName").asText());
    }

    @Test
    void previewMembersContainMappedRecipientDisplay() throws Exception {
        var tasks = mock(LearningTaskPublication.class);
        var providers = mock(TestTaskPorts.class);
        var displays = mock(LearningTaskRecipientDisplays.class);
        var subject = AssignmentSubject.account(42L);
        var member = new PreviewMember(subject, "AVAILABLE", 42L, null, false);
        when(tasks.previewMembers(1L, 7L, 1, 20)).thenReturn(new PreviewMemberPage(List.of(member), 1, 20, 1));
        when(providers.authorize(any(), any(), any())).thenReturn(9L);
        when(displays.previews(eq(9L), eq(1L), eq(List.of(subject))))
                .thenReturn(Map.of(subject.key(), new Display("学习账号", List.of(), null)));
        var drafts = new LearningTaskDraftConverter();
        var mvc = MockMvcBuilders.standaloneSetup(new LearningTaskPublicationController(tasks, mock(LearningTaskLifecycle.class),
                providers, drafts, new LearningPublicationConverter(), displays)).build();

        var response = mvc.perform(get("/v1/admin/learning-tasks/1/audience-previews/7/members").accept("application/json"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var body = new ObjectMapper().readTree(response);
        assertTrue(body.path("items").path(0).has("recipientDisplay"), response);
        assertEquals("学习账号", body.path("items").path(0).path("recipientDisplay").path("displayName").asText());
        assertTrue(body.path("items").path(0).path("recipientDisplay").path("organizations").isArray());
        assertTrue(body.path("items").path(0).path("recipientDisplay").path("organizations").isEmpty());
    }

    @Test
    void displayReaderFiltersOrganizationsAndOmitsUnavailableNames() {
        var scopes = mock(LearningTaskScopePolicy.class);
        var persons = mock(PersonBusinessScopes.class);
        var catalog = mock(PersonCatalog.class);
        var names = mock(LearningRecipientReader.class);
        when(scopes.coveredRecipients(anyList(), anyList(), anyBoolean())).thenAnswer(call ->
                call.<List<AssignmentSubject>>getArgument(0).stream().filter(subject ->
                        call.<Boolean>getArgument(2) ? scopes.optionCovered(subject.type(),
                                subject.personId() == null ? subject.userId() : subject.personId(), call.getArgument(1))
                                : scopes.selectedRecipientCovered(subject, call.getArgument(1)))
                        .map(AssignmentSubject::key).collect(java.util.stream.Collectors.toSet()));
        var reader = new LearningTaskRecipientDisplays(scopes, persons, catalog, names);
        var person = AssignmentSubject.person("person-1");
        var account = AssignmentSubject.account(42L);
        var unavailable = AssignmentSubject.person("person-4");
        var hidden = AssignmentSubject.person("person-5");
        var ceilings = List.of(new Target("ORGANIZATION", null, "org-1"));
        var now = LocalDateTime.of(2026, 11, 26, 9, 0);
        when(scopes.selectedRecipientCeilings(9L, 1L)).thenReturn(ceilings);
        when(scopes.selectedRecipientCovered(person, ceilings)).thenReturn(true);
        when(scopes.selectedRecipientCovered(account, ceilings)).thenReturn(true);
        when(scopes.selectedRecipientCovered(unavailable, ceilings)).thenReturn(true);
        when(scopes.selectedRecipientCovered(hidden, ceilings)).thenReturn(false);
        when(names.selectedNames(false, List.of("person-1", "person-4"))).thenReturn(List.of(
                new LearningRecipientReader.Item("person-1", "person-1", "张三", "软件 1 班"),
                new LearningRecipientReader.Item("person-4", "person-4", " ", null)));
        when(names.selectedNames(true, List.of("42"))).thenReturn(List.of(
                new LearningRecipientReader.Item("42", null, "学习账号", null)));
        when(persons.now()).thenReturn(now);
        when(persons.positiveOrganizationFacts(List.of("person-1"), now)).thenReturn(Map.of("person-1", List.of(
                new cn.jualn.miniapp.module.person.api.OrganizationFact("org-1", "第一党支部", "ACTIVE"),
                new cn.jualn.miniapp.module.person.api.OrganizationFact("org-2", "hidden", "ACTIVE"))));
        when(persons.developmentStages(List.of("person-1"), now, false)).thenReturn(Map.of());
        when(catalog.value()).thenReturn(new PersonCatalog.Catalog("test", "PROPOSED", List.of()));

        var result = reader.assignments(9L, 1L, List.of(person, account, unavailable, hidden));

        assertEquals("张三", result.get(person.key()).displayName());
        assertEquals(List.of(new Organization("org-1", "第一党支部")), result.get(person.key()).organizations());
        assertEquals("软件 1 班", result.get(person.key()).disambiguation());
        assertEquals("学习账号", result.get(account.key()).displayName());
        assertTrue(result.get(account.key()).organizations().isEmpty());
        assertFalse(result.containsKey(unavailable.key()));
        assertFalse(result.containsKey(hidden.key()));
        verify(names).selectedNames(false, List.of("person-1", "person-4"));
    }

    private TaskDetail task() {
        var at = LocalDateTime.of(2026, 11, 26, 8, 0);
        return new TaskDetail(1L, "学习任务", "说明", null, TaskStatus.PUBLISHED,
                new TaskRequirements(true, 0, 0, 0, List.of()), false, at.plusDays(1), 1L,
                null, 1L, 9L, at, at, at, null, null, null, null, null,
                new Target("ORGANIZATION", null, "org-1"));
    }

    private AssignmentDetail assignment(AssignmentSubject subject) {
        return new AssignmentDetail(7L, 1L, 42L, AllocationStatus.ACTIVE, AssignmentProgress.NOT_STARTED, "NOT_STARTED", 1L, 9L,
                LocalDateTime.of(2026, 11, 26, 8, 0), null, null, null, null, null, null, null, null, null,
                subject, null, null);
    }
}
