package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.learningtask.model.CreditPeriod;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.credit.PlanTaskCredits;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.web.credit.CreditManagementRequest;
import cn.jualn.miniapp.module.learningtask.web.credit.CreditSelectionJson;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftRequest;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LearningCreditDateTest {
    private final com.fasterxml.jackson.databind.ObjectMapper json =
            new JacksonConfig().objectMapper(Jackson2ObjectMapperBuilder.json());
    private static final LocalDate DAY = LocalDate.parse("2026-10-01");
    private static final String SINGLE = """
            {"planId":"plan","revisionId":"rev","creditedOn":"2026-10-01"}
            """;
    private static final String PERIOD = """
            {"planId":"plan","revisionId":"rev","creditedOn":"2026-10-01",
             "period":{"from":"2026-09-30","through":"2026-10-02"}}
            """;

    @Test
    void createEditCorrectionAndBackfillShareCanonicalDate() throws Exception {
        var create = """
                {"title":"专题","description":"","requirements":{"confirmationRequired":false,"minimumTextLength":1,"minimumFiles":0,
                "maximumFiles":0,"allowedFileKinds":[]},"reviewRequired":true,"firstDeadline":"2026-10-10T12:00:00+08:00",
                "managementTarget":{"type":"PLATFORM"},"credit":%s}
                """.formatted(SINGLE);
        var draft = json.readValue(create, LearningTaskDraftRequest.Create.class).credit();
        assertEquals(DAY, draft.creditedOn());
        assertNull(draft.period());
        var edit = json.readValue("""
                {"credit":%s}
                """.formatted(PERIOD), LearningTaskDraftRequest.Edit.class).credit();
        assertEquals(DAY, edit.creditedOn());
        assertEquals(new CreditPeriod(DAY.minusDays(1), DAY.plusDays(1)), edit.period());
        assertEquals(draft, json.readValue("""
                {"credit":%s,"reason":"归属确认"}
                """.formatted(SINGLE), CreditManagementRequest.Preview.class).credit());
        assertEquals(edit, json.readValue("""
                {"assignmentIds":["11"],"credit":%s,"reason":"补算"}
                """.formatted(PERIOD), CreditManagementRequest.Backfill.class).credit());
        var storage = new LearningTaskStorageJson(json);
        assertFalse(json.readTree(storage.write(draft)).has("period"));
        assertEquals(draft, storage.read(storage.write(draft), CreditSelection.class));
        assertEquals(edit, storage.read(storage.write(edit), CreditSelection.class));
    }

    @Test
    void rejectsMissingInvalidOrOutOfPeriodDateEvenWithinOneQuarter() throws Exception {
        for (String raw : new String[]{
                """
                {"planId":"plan","revisionId":"rev","period":{"from":"2026-10-01","through":"2026-10-02"}}
                """,
                SINGLE.replace("2026-10-01", "0999-01-01"), SINGLE.replace("2026-10-01", "2026-02-30"),
                SINGLE.replace("2026-10-01", "10000-01-01"),
                PERIOD.replace("2026-10-01", "2026-10-03"),
                PERIOD.replace("2026-09-30", "2026-10-03"),
                """
                {"planId":"plan","revisionId":"rev","creditedOn":"2026-10-01","period":null}
                """}) {
            var error = assertThrows(ContractProblemException.class, () -> CreditSelectionJson.credit(json.readTree(raw)));
            assertEquals(400, error.getStatus().value());
        }
        assertEquals(LocalDate.parse("1000-01-01"), CreditSelectionJson.credit(json.readTree(SINGLE.replace("2026-10-01", "1000-01-01"))).creditedOn());
        assertEquals(LocalDate.parse("9999-12-31"), CreditSelectionJson.credit(json.readTree(SINGLE.replace("2026-10-01", "9999-12-31"))).creditedOn());
        assertThrows(IllegalArgumentException.class, () -> new CreditSelection("plan", "rev", null, null, null));
        assertThrows(IllegalStateException.class, () -> new LearningTaskStorageJson(json)
                .read("""
                        {"planId":"p","revisionId":"r"}
                        """, CreditSelection.class));
    }

    @Test
    void ledgerScopeDefaultsToDayOrRetainsRealBusinessRange() throws Exception {
        var owner = mock(LearningCreditAccounting.class);
        var credits = new PlanTaskCredits(owner, mock(LearningTaskScopePolicy.class));
        credits.creditFact(CreditSelectionJson.credit(json.readTree(SINGLE)), "person", 11L, 22L, 33L, "APPROVED", true, false);
        credits.creditFact(CreditSelectionJson.credit(json.readTree(PERIOD)), "person", 11L, 22L, 33L, "APPROVED", true, false);
        var captor = ArgumentCaptor.forClass(LearningCreditAccounting.CreditUpdate.class);
        verify(owner, times(2)).update(captor.capture());
        var updates = captor.getAllValues();
        assertEquals(DAY, updates.get(0).from());
        assertEquals(DAY, updates.get(0).through());
        assertEquals(DAY, updates.get(1).creditedOn());
        assertEquals(DAY.minusDays(1), updates.get(1).from());
        assertEquals(DAY.plusDays(1), updates.get(1).through());
    }
}
