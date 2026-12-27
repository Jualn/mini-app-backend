package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.article.api.ArticleReferenceReadService;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.OrganizationSelection;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.CreditPeriod;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskConfigurationQueries;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskClosure;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskConfigurationController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LearningTaskConfigurationTest {
    private final LocalDateTime now = LocalDateTime.of(2026, 11, 22, 18, 0);
    private LearningAssignment assignment(String allocation, String progress, LocalDateTime until) {
        var row = new LearningAssignment();
        row.setAllocationStatus(allocation); row.setProgress(progress); row.setSupplementDeadline(until);
        return row;
    }
    @Test void closureUsesAllActiveRecordsAndExactDeadlineBoundaries() {
        assertEquals("NOT_PUBLISHED", LearningTaskClosure.evaluate("DRAFT", now, List.of(), now).reason());
        assertEquals(now.plusMinutes(1), LearningTaskClosure.evaluate("PUBLISHED", now.plusMinutes(1), List.of(), now).recheckAt());
        assertTrue(LearningTaskClosure.evaluate("PUBLISHED", now, List.of(), now).allowed());
        var rejected = assignment("ACTIVE", "REJECTED", now.plusHours(2));
        var later = assignment("ACTIVE", "REJECTED", now.plusHours(4));
        var pending = assignment("ACTIVE", "PENDING_REVIEW", null);
        assertEquals("PENDING_REVIEW", LearningTaskClosure.evaluate("PUBLISHED", now, List.of(rejected, pending), now).reason());
        assertEquals(now.plusHours(4), LearningTaskClosure.evaluate("PUBLISHED", now, List.of(rejected, later), now).recheckAt());
        assertTrue(LearningTaskClosure.evaluate("PUBLISHED", now, List.of(rejected, later), now.plusHours(4)).allowed());
        pending.setAllocationStatus("REVOKED");
        assertTrue(LearningTaskClosure.evaluate("PUBLISHED", now, List.of(pending), now).allowed());
    }
    @Test void actualSummaryControllerUsesAuthorizedMinimalLabelsAndApplicationJackson() throws Exception {
        var tasks = mock(LearningTaskQueries.class); var auth = mock(LearningTaskAuthorizationPolicy.class);
        var scopes = mock(LearningTaskScopePolicy.class); var ledger = mock(LearningTaskLedgerMapper.class);
        var articles = mock(ArticleReferenceReadService.class);
        var credits = mock(LearningCreditAccounting.class);
        when(auth.authorize(TaskAction.READ, 11L, null)).thenReturn(9L);
        var audience = new TaskAudience(List.of("p"), List.of(), List.of(), null,
                List.of(new OrganizationSelection("org", List.of("p"))));
        var task = new TaskDetail(11, "学习", "说明", 77L, TaskStatus.PUBLISHED,
                new TaskRequirements(true, 0, 0, 0, List.of()), false, now, 1, audience, 1, 9, now, now, now, null, null, null, null,
                "AVAILABLE", new Target("ORGANIZATION", null, "org"));
        when(tasks.get(11)).thenReturn(task);
        when(scopes.configurationOrganizationName(9, 11, "org")).thenReturn("第一组织");
        when(articles.publicTitle(77)).thenReturn("学习材料");
        when(ledger.assignments(11)).thenReturn(List.of(assignment("ACTIVE", "PENDING_REVIEW", null)));
        var queries = new LearningTaskConfigurationQueries(tasks, auth, scopes, ledger, articles, credits,
                Clock.fixed(Instant.parse("2026-11-22T10:00:00Z"), ZoneOffset.UTC));
        var json = new JacksonConfig().objectMapper(Jackson2ObjectMapperBuilder.json());
        var mvc = MockMvcBuilders.standaloneSetup(new LearningTaskConfigurationController(queries))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
        var response = mvc.perform(get("/v1/admin/learning-tasks/11/configuration-summary"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store")).andReturn();
        var body = json.readTree(response.getResponse().getContentAsByteArray());
        assertEquals("第一组织", body.path("responsibleLabel").asText());
        assertEquals("学习材料", body.path("articleTitle").asText());
        assertTrue(body.path("closure").path("allowed").isBoolean());
        assertFalse(body.path("closure").path("allowed").asBoolean());
        assertFalse(body.path("closure").has("recheckAt"));
        assertTrue(body.path("organizations").get(0).path("organizationId").isTextual());
        verify(auth).authorize(TaskAction.READ, 11L, null); verify(scopes).finish(9, false);
        var file = Path.of("target/learning-task-detail/http-responses.json"); Files.createDirectories(file.getParent());
        json.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), List.of(Map.of("schema", "LearningTaskConfigurationSummary", "status", 200, "body", body)));
        reset(articles);
        var hidden = new TaskDetail(11, "学习", null, 77L, TaskStatus.DRAFT, task.requirements(), false, now, 1, null, 1, 9, now, now,
                null, null, null, null, null, "UNAVAILABLE", new Target("PLATFORM", null, null));
        when(tasks.get(11)).thenReturn(hidden);
        var summary = queries.get(11);
        assertNull(summary.articleTitle()); assertEquals("平台", summary.responsibleLabel());
        verifyNoInteractions(articles); assertEquals("NOT_PUBLISHED", summary.closure().reason());
        verifyNoInteractions(credits);
        assertFalse(body.has("creditReward"));

        var credit = new CreditSelection("plan", "old-revision", new CreditPeriod(now.toLocalDate(), now.toLocalDate()), "CUSTOM_LEARNING", now.toLocalDate());
        var withCredit = new TaskDetail(11, "学习", "说明", null, TaskStatus.DRAFT,
                task.requirements(), true, now, 1, null, 1, 9, now, now, null, null, null, null, null,
                null, new Target("ORGANIZATION", null, "org"), 1L, true, credit, null, null);
        when(tasks.get(11)).thenReturn(withCredit);
        when(credits.rewardSummary("plan", "old-revision", "CUSTOM_LEARNING"))
                .thenReturn(new LearningCreditAccounting.RewardSummary("org", "年度制度", "专题学习", "1.50", "AUTHORIZED_EXTENSION"));
        when(scopes.configurationOrganizationReadable(9, 11, "org")).thenReturn(true);
        var credited = mvc.perform(get("/v1/admin/learning-tasks/11/configuration-summary"))
                .andExpect(status().isOk()).andReturn();
        var rewardBody = json.readTree(credited.getResponse().getContentAsByteArray());
        var reward = rewardBody.path("creditReward");
        assertEquals("年度制度", reward.path("planName").asText());
        assertEquals("专题学习", reward.path("ruleName").asText());
        assertEquals("1.50", reward.path("points").asText());
        assertEquals("AUTHORIZED_EXTENSION", reward.path("deadlinePolicy").asText());
        assertFalse(reward.has("organizationId"));
        assertEquals("plan", reward.path("planId").asText());
        assertEquals("old-revision", reward.path("revisionId").asText());
        assertEquals("CUSTOM_LEARNING", reward.path("project").asText());
        json.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), List.of(
                Map.of("schema", "LearningTaskConfigurationSummary", "status", 200, "body", body),
                Map.of("schema", "LearningTaskConfigurationSummary", "status", 200, "body", rewardBody)));
        when(scopes.configurationOrganizationReadable(9, 11, "org")).thenReturn(false);
        var denied = queries.get(11);
        assertNull(denied.creditReward());
        assertEquals("第一组织", denied.responsibleLabel());
        assertEquals("NOT_PUBLISHED", denied.closure().reason());
        when(credits.rewardSummary("plan", "old-revision", "CUSTOM_LEARNING")).thenReturn(null);
        var unavailable = queries.get(11);
        assertNull(unavailable.creditReward());
        assertEquals("第一组织", unavailable.responsibleLabel());
    }
}
