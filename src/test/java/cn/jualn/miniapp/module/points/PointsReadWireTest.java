package cn.jualn.miniapp.module.points;

import cn.jualn.miniapp.module.points.service.assessment.PointsAssessments;
import cn.jualn.miniapp.module.points.service.entry.PointsEntrySource;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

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
}
