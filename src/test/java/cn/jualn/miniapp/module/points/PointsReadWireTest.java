package cn.jualn.miniapp.module.points;

import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditPeriod;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.PlanRevision;
import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;
import cn.jualn.miniapp.module.points.service.assessment.PointsAssessments;
import cn.jualn.miniapp.module.points.service.entry.PointsProjectSummary;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService.EntryDetail;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService.PersonalSummary;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService.PlanSummary;
import cn.jualn.miniapp.module.points.web.query.PointsEntryResponse;
import cn.jualn.miniapp.module.points.web.query.PointsSummaryResponse;
import cn.jualn.miniapp.module.points.service.entry.PointsEntrySource;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PointsReadWireTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void noticeRowsKeepNoticeAndExplicitTerminalCursor() {
        var notice = new PointsAssessments.NoticeDetail("notice-1", "title", null,
                new PointsAssessments.DatePeriod("2026-01-01", "2026-01-31"),
                "2026-02-01T00:00:00Z", "2026-02-02T00:00:00Z", List.of("TOTAL"), false);
        var row = new PointsAssessments.NoticeRow(true, null, null, "2.00", null);
        var wire = json.valueToTree(new PointsAssessments.NoticeRows(notice, List.of(row), null));
        assertEquals("notice-1", wire.at("/notice/noticeId").asText());
        assertTrue(wire.has("nextCursor"));
        assertTrue(wire.get("nextCursor").isNull());
        assertTrue(wire.at("/items/0/mine").asBoolean());
        assertFalse(wire.at("/items/0").has("projects"));
    }

    @Test
    void entrySourcesDoNotEmitIdentifiersOfOtherEvidenceKinds() {
        var wire = json.valueToTree(new PointsEntrySource("SERVICE_PARTICIPATION", "record-1", "session-1",
                null, null, null, null));
        assertEquals(3, wire.size());
        assertEquals("session-1", wire.path("sessionId").asText());
        assertFalse(wire.has("claimId"));
    }

    @Test
    void entryProjectionKeepsHistoricalWireTimeAndOnlyItsEvidenceFields() {
        var postedAt = LocalDateTime.parse("2026-02-01T00:00:01.123456");
        var source = new PointsEntrySource("COMPETITION", "award", null, "claim", null, null, null);
        var row = new EntryDetail("entry", "person", "org", new PlanRevision("plan", "revision"), "COMPETITION",
                null, null, source, "COUNTED", "COUNTED", "title", "竞赛认定已确认", "1.50", null,
                postedAt, postedAt.plusSeconds(1), "3.1", null, null);
        var body = json.valueToTree(PointsEntryResponse.from(new PageResult<>(List.of(row), "more")));
        assertEquals("more", body.path("nextCursor").asText());
        assertEquals("2026-02-01T00:00:01.123456Z", body.at("/items/0/postedAt").asText());
        assertEquals("2026-02-01T00:00:02.123456Z", body.at("/items/0/updatedAt").asText());
        assertEquals("1.50", body.at("/items/0/points").asText());
        assertEquals("claim", body.at("/items/0/source/claimId").asText());
        assertFalse(body.at("/items/0/source").has("taskId"));
        assertFalse(body.at("/items/0").has("minutes"));
        assertFalse(body.at("/items/0").has("evidence"));
        assertEquals("3.1", row.evidence().version());
    }

    @Test
    void summaryLeavesRoundedTotalsAndProjectCountsAlone() {
        var day = LocalDate.parse("2026-02-01");
        var result = new PersonalSummary(new PlanSummary("plan", "org", "name", "ACTIVE", "3", null),
                new CreditPeriod(day, day), "person", day.atStartOfDay(), "0.23", List.of(
                new PointsProjectSummary("VOLUNTEERING", null, "0.17", BigInteger.ONE, BigInteger.valueOf(20)),
                new PointsProjectSummary("DUTY_SERVICE", null, "0.06", BigInteger.ONE, BigInteger.TEN)));
        var wire = PointsSummaryResponse.from(result);
        assertEquals("2026-02-01T00:00:00Z", wire.evaluatedAt());
        assertEquals("0.23", wire.totalPoints());
        assertEquals(result.projects(), wire.projects());
        assertEquals(BigInteger.TEN, wire.projects().get(1).minutes());
    }
}
