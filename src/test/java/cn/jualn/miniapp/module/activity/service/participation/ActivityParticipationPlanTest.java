package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActivityParticipationPlanTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ActivityServiceParticipation points = mock(ActivityServiceParticipation.class);

    @Test
    void preservesCreditEvidenceWindowAndValidationOrder() throws Exception {
        var document = json.readTree("""
                {"category":"VOLUNTEERING","allocation":"AUTO_SINGLE",
                 "responsiblePersonId":"person-1","credit":{"enabled":false},
                 "sessions":[{"sessionKey":"session-1","capacity":5,
                   "arrangement":{"title":"Session","date":"2026-12-15","attendanceRule":{
                     "mode":"CHECK_IN_OUT","startsAt":"2026-12-15T08:00:00.123456789+08:00",
                     "endsAt":"2026-12-15T09:00:00+08:00"}}}]}
                """);
        var revisions = List.of("revision-1");
        when(points.validateCredit("org-1", "Activity", "VOLUNTEERING", "{\"enabled\":false}"))
                .thenReturn(revisions);

        var plan = ActivityParticipationPlan.validated(document, "org-1", "Activity", points);
        var session = plan.sessions().get(0);
        assertEquals("{\"enabled\":false}", plan.creditJson());
        assertEquals("session-1", session.key());
        assertEquals(5, session.capacity());
        assertEquals(LocalDateTime.parse("2026-12-15T00:00:00.123456"), session.arrangement().starts());
        assertEquals(LocalDateTime.parse("2026-12-15T01:00:00"), session.arrangement().ends());
        var validation = inOrder(points);
        validation.verify(points).validateCredit("org-1", "Activity", "VOLUNTEERING", "{\"enabled\":false}");
        validation.verify(points).validateCreditDate(revisions, LocalDate.of(2026, 12, 15));
        validation.verify(points).validateResponsible("org-1", "VOLUNTEERING", "person-1");
    }

    @Test
    void validatesCreditBeforeReadingMalformedSessionFields() throws Exception {
        var document = json.readTree("""
                {"category":"VOLUNTEERING","allocation":"AUTO_SINGLE","credit":{"enabled":false},
                 "sessions":[{"sessionKey":"session-1","capacity":null,"arrangement":{}}]}
                """);
        assertThrows(ContractProblemException.class,
                () -> ActivityParticipationPlan.validated(document, "org-1", "Activity", points));
        verify(points).validateCredit("org-1", "Activity", "VOLUNTEERING", "{\"enabled\":false}");
        verifyNoMoreInteractions(points);
    }
}
