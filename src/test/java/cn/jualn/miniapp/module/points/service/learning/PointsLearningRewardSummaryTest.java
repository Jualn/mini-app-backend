package cn.jualn.miniapp.module.points.service.learning;

import cn.jualn.miniapp.module.points.mapper.PointsLearningMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;

class PointsLearningRewardSummaryTest {
    @Test
    void exactSavedRevisionAndProjectNotLatestOptions() throws Exception {
        var plans = mock(PointsPlanMapper.class);
        var planService = mock(PointsPlanService.class);
        var json = new ObjectMapper();
        var service = new PointsLearningCredits(planService, plans, mock(PointsLearningMapper.class),
                mock(ServiceHoursMapper.class), mock(PointsQueryService.class));
        var revision = new PointsPlanMapper.Revision("old", "plan", LocalDate.of(2026, 1, 1), "{}",
                LocalDateTime.of(2026, 1, 1, 0, 0));
        when(plans.plan("plan", false)).thenReturn(new PointsPlanMapper.Plan("plan", "org", "历史制度",
                "RETIRED", 4, "new"));
        when(plans.revision("plan", "old")).thenReturn(revision);
        when(planService.policy(revision)).thenReturn(json.readTree("""
                {"settings":{"learningDeadline":"AUTHORIZED_EXTENSION"},
                 "rules":[{"project":"LEARNING_TASK","kind":"APPROVED_TASK","points":"1.00"},
                 {"project":"CUSTOM_LEARNING","name":"专题学习","source":"LEARNING_TASK","kind":"FIXED_PER_COMPLETION","points":"2.50"},
                 {"project":"CUSTOM_OTHER","name":"志愿","source":"VOLUNTEERING","kind":"FIXED_PER_COMPLETION","points":"3.00"}]}
                """));

        var exact = service.rewardSummary("plan", "old", "CUSTOM_LEARNING");
        assertEquals("org", exact.organizationId());
        assertEquals("历史制度", exact.planName());
        assertEquals("专题学习", exact.ruleName());
        assertEquals("2.50", exact.points());
        assertEquals("AUTHORIZED_EXTENSION", exact.deadlinePolicy());
        var standard = service.rewardSummary("plan", "old", null);
        assertEquals("1.00", standard.points());
        assertNull(standard.ruleName());
        assertNull(service.rewardSummary("plan", "old", "CUSTOM_OTHER"));
        assertNull(service.rewardSummary("plan", "old", "CUSTOM_MISSING"));
        assertNull(service.rewardSummary("plan", "old", "*"));
        assertNull(service.rewardSummary("plan", "missing", null));
        assertNull(service.rewardSummary("missing", "old", null));
        verify(plans, never()).effectiveThrough(anyString(), any());
        verify(plans, never()).plans(anySet(), anyInt(), anyInt());
    }

    @Test
    void historicalRevisionWithoutSettingsStillDisplaysActualReward() throws Exception {
        var plans = mock(PointsPlanMapper.class);
        var planService = mock(PointsPlanService.class);
        var json = new ObjectMapper();
        var service = new PointsLearningCredits(planService, plans, mock(PointsLearningMapper.class),
                mock(ServiceHoursMapper.class), mock(PointsQueryService.class));
        var revision = new PointsPlanMapper.Revision("old", "plan", LocalDate.of(2026, 12, 8), "{}",
                LocalDateTime.of(2026, 12, 8, 0, 0));
        when(plans.plan("plan", false)).thenReturn(new PointsPlanMapper.Plan("plan", "org", "积分标准",
                "ACTIVE", 1, "old"));
        when(plans.revision("plan", "old")).thenReturn(revision);
        var policy = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree("""
                {"historyVisibility":"MEMBERSHIP_PERIOD_ONLY","classificationRules":[],
                 "rules":[{"project":"LEARNING_TASK","kind":"APPROVED_TASK","points":"1.00"}]}
                """);
        when(planService.policy(revision)).thenReturn(policy);
        var actual = service.rewardSummary("plan", "old", null);
        assertEquals("1.00", actual.points());
        assertEquals("AUTHORIZED_EXTENSION", actual.deadlinePolicy());
        policy.putObject("settings").put("learningDeadline", "ON_TIME_ONLY");
        assertEquals("ON_TIME_ONLY", service.rewardSummary("plan", "old", null).deadlinePolicy());
        ((com.fasterxml.jackson.databind.node.ObjectNode) policy.get("settings")).put("learningDeadline", "UNKNOWN");
        assertNull(service.rewardSummary("plan", "old", null));
    }

    @Test
    void optionsProjectOnlyLearningRulesAndStopAtTheRequestedWindow() throws Exception {
        var plans = mock(PointsPlanMapper.class);
        var planService = mock(PointsPlanService.class);
        var clock = mock(ServiceHoursMapper.class);
        var json = new ObjectMapper();
        var service = new PointsLearningCredits(planService, plans, mock(PointsLearningMapper.class),
                clock, mock(PointsQueryService.class));
        var now = LocalDateTime.of(2026, 1, 2, 12, 0);
        when(clock.now()).thenReturn(now);
        var candidates = java.util.List.of(
                new PointsPlanMapper.EffectivePlanRevision("ignored", "org", "Other", "r0", now.toLocalDate(), "other", now),
                new PointsPlanMapper.EffectivePlanRevision("first", "org", "Learning", "r1", now.toLocalDate(), "learning", now),
                new PointsPlanMapper.EffectivePlanRevision("second", "org", "Second", "r2", now.toLocalDate(), "learning", now));
        when(plans.currentLearningCandidates(eq("org"), any(LocalDate.class), eq(0), eq(100))).thenReturn(candidates);
        when(planService.policy(any())).thenAnswer(call -> {
            PointsPlanMapper.Revision row = call.getArgument(0);
            return json.readTree("other".equals(row.policy()) ? """
                    {"rules":[{"project":"VOLUNTEERING","kind":"AGGREGATE_MINUTES","minutesPerPoint":60}]}
                    """ : """
                    {"rules":[{"project":"LEARNING_TASK","kind":"APPROVED_TASK","points":"1.00"},
                    {"project":"CUSTOM_READ","name":"专题阅读","source":"LEARNING_TASK","kind":"FIXED_PER_COMPLETION","points":"2.50"},
                    {"project":"CUSTOM_OTHER","name":"其他","source":"VOLUNTEERING","kind":"FIXED_PER_COMPLETION","points":"5.00"}],
                    "classificationRules":[],"settings":{"learningDeadline":"ON_TIME_ONLY","population":{"excludedPersonIds":["private"]}}}
                    """);
        });
        var first = service.options(1L, "org", 1, null);
        assertEquals(1, first.items().size());
        var option = first.items().get(0);
        assertEquals("first", option.planId());
        assertEquals("ON_TIME_ONLY", option.deadlinePolicy());
        assertEquals(java.util.List.of("LEARNING_TASK", "CUSTOM_READ"), option.rules().stream().map(r -> r.project()).toList());
        assertEquals("2.50", option.rules().get(1).points());
        var serialized = json.valueToTree(option);
        assertEquals(false, serialized.has("settings"));
        assertEquals(false, serialized.has("classificationRules"));
        assertEquals(false, serialized.has("publishedAt"));
        var second = service.options(1L, "org", 1, first.nextCursor());
        assertEquals("second", second.items().get(0).planId());
        assertNull(second.nextCursor());
        verify(plans, times(2)).currentLearningCandidates(eq("org"), any(LocalDate.class), eq(0), eq(100));
        verify(plans, never()).effectiveThrough(anyString(), any());
        verify(plans, never()).plans(anySet(), anyInt(), anyInt());
    }

    @Test
    void unavailableOptionalRewardDoesNotBecomeZero() {
        var plans = mock(PointsPlanMapper.class);
        when(plans.plan("plan", false)).thenThrow(new DataAccessResourceFailureException("unavailable"));
        var service = new PointsLearningCredits(mock(PointsPlanService.class), plans, mock(PointsLearningMapper.class),
                mock(ServiceHoursMapper.class), mock(PointsQueryService.class));
        assertNull(service.rewardSummary("plan", "old", null));
    }
}
