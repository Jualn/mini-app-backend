package cn.jualn.miniapp.module.points.service.entry;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.CompetitionMapper;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper;
import cn.jualn.miniapp.module.points.mapper.PointsLearningMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PointsLearningDateTest {
    @Test
    void reportAndEntryUseOnlyExplicitDateWhilePreservingActualBusinessPeriod() throws Exception {
        var json = new ObjectMapper();
        var planService = mock(PointsPlanService.class);
        var plans = mock(PointsPlanMapper.class);
        var entries = mock(PointsEntryMapper.class);
        var learning = mock(PointsLearningMapper.class);
        var competition = mock(CompetitionMapper.class);
        var eligibility = mock(ServiceHoursMapper.class);
        var plan = new PointsPlanMapper.Plan("plan", "org", "plan", "ACTIVE", 1, "rev");
        var revision = new PointsPlanMapper.Revision("rev", "plan", LocalDate.parse("2026-01-01"), "{}", LocalDateTime.parse("2026-01-01T00:00:00"));
        var day = LocalDate.parse("2026-10-01");
        var posted = LocalDateTime.parse("2026-11-05T08:12:30");
        var row = new PointsLearningMapper.Entry("entry", "plan", "rev", "org", "person", 11, 22, 33,
                day.minusDays(1), day.plusDays(1), "COUNTED", "COUNTED", "已通过", posted, posted, 1,
                "跨季度任务", null, "LEARNING_TASK", day);
        when(plans.effectiveThrough(eq("plan"), any())).thenReturn(List.of(revision));
        when(planService.requirePlan("plan", false)).thenReturn(plan);
        when(planService.policy(revision)).thenReturn(json.readTree("""
                {"settings":{},"rules":[{"project":"LEARNING_TASK","kind":"APPROVED_TASK","points":"1.50"}]}
                """));
        when(learning.facts(eq("plan"), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            LocalDate from = call.getArgument(5), through = call.getArgument(6);
            return (from == null || !day.isBefore(from)) && (through == null || !day.isAfter(through)) ? List.of(row) : List.of();
        });
        when(eligibility.eligibility(anyList())).thenAnswer(call -> {
            List<ServiceHoursMapper.EligibilityKey> keys = call.getArgument(0);
            assertEquals(1, keys.size());
            assertEquals(day, keys.get(0).day());
            assertEquals(day.plusDays(1).atStartOfDay().minusHours(8), keys.get(0).firstEnd());
            assertEquals(day.atStartOfDay().minusHours(8), keys.get(0).lastStart());
            return List.of(new ServiceHoursMapper.EligibilityRow(0, 2024, null, null, null, true, null, null, null));
        });
        var scoring = new PointsScoring(planService, plans, entries, learning, competition, eligibility, json);
        var selection = new PointsScoring.Selection(null, false);
        var people = Set.of("person");
        assertEquals("0.00", scoring.scoreByPerson(plan, people, "org", day.minusMonths(1), day.minusDays(1), selection).get("person").total());
        var october = scoring.scoreByPerson(plan, people, "org", day, day.plusMonths(1).minusDays(1), selection).get("person");
        assertEquals("1.50", october.total());
        assertEquals(java.math.BigInteger.ONE, october.projects().get(0).count());
        assertEquals(day, october.evidence().get(0).occurredOn());
        assertEquals("0.00", scoring.scoreByPerson(plan, people, "org", day.plusDays(1), day.plusMonths(1).minusDays(1), selection).get("person").total());
        assertEquals("1.50", scoring.scoreByPerson(plan, people, "org", day.minusDays(1), day.plusDays(1), selection).get("person").total());

        var reads = new PointsQueryService(planService, plans, entries, learning, competition, eligibility,
                mock(ServiceHoursAuthorization.class), mock(PersonBusinessScopes.class), scoring);
        var detail = reads.learningEntry("plan", 22L);
        assertEquals(day, detail.creditedOn());
        assertEquals(day.minusDays(1), detail.scopePeriod().from());
        assertEquals(day.plusDays(1), detail.scopePeriod().through());
        assertEquals("1.50", detail.points());
        assertEquals("2026-11-05T08:12:30Z", detail.postedAt());
    }

    @Test
    void realMapperUsesExplicitDatePredicatesAndNoPeriodFallback() throws Exception {
        var sql = new Configuration();
        try (var stream = getClass().getResourceAsStream("/mapper/PointsLearningMapper.xml")) {
            new XMLMapperBuilder(stream, sql, "mapper/PointsLearningMapper.xml", sql.getSqlFragments()).parse();
        }
        var bound = sql.getMappedStatement(PointsLearningMapper.class.getName() + ".facts")
                .getBoundSql(Map.of("plan", "plan", "people", Set.of("person"),
                        "from", LocalDate.parse("2026-10-01"), "through", LocalDate.parse("2026-10-31")));
        String query = bound.getSql().replaceAll("\\s+", " ");
        assertTrue(query.contains("e.credited_on >= ?"));
        assertTrue(query.contains("e.credited_on <= ?"));
        assertTrue(query.contains("ORDER BY e.credited_on DESC"));
        assertFalse(query.contains("COALESCE"));
    }
}
