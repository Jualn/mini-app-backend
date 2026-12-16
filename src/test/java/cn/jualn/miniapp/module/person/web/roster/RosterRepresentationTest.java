package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.roster.PartyPersonnelEffect;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.person.api.PersonCohort;
import cn.jualn.miniapp.module.person.model.roster.RosterImportBatch;
import cn.jualn.miniapp.module.person.model.roster.RosterImportCommand;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;
import cn.jualn.miniapp.module.person.model.roster.RosterImportResults;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory;
import cn.jualn.miniapp.module.person.service.support.PersonnelValues;
import cn.jualn.miniapp.module.person.web.PersonnelRequestBody;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RosterRepresentationTest {
    private final ObjectMapper http = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());

    @Test
    void cohortIsExplicitAndUnavailableHistoryIsDifferentFromEmptyHistory() {
        var cohort = new PersonCohort("c", "org", "FULL_PARTY_MEMBER", 3, null);
        var row = http.valueToTree(PartyPersonnelResponses.Member.from(member(cohort, null)));
        assertTrue(row.at("/cohort/number").isInt());
        assertEquals("c", row.at("/cohort/cohortId").textValue());
        assertFalse(row.get("cohort").has("startsOn"));
        assertFalse(row.has("stageHistory"));

        var empty = http.valueToTree(PartyPersonnelResponses.Member.from(member(cohort, List.of())));
        assertTrue(empty.get("stageHistory").isArray());
        assertEquals(0, empty.get("stageHistory").size());
        var history = List.of(new PartyPersonnelDirectory.StageExperience(
                "previous", "PARTY_ACTIVIST", null, null, LocalDate.of(2025, 6, 15)));
        var detail = http.valueToTree(PartyPersonnelResponses.Member.from(member(cohort, history)));
        assertEquals("2025-06-15", detail.at("/stageHistory/0/endedBefore").textValue());
        assertFalse(detail.at("/stageHistory/0").has("cohort"));
    }

    private PartyPersonnelDirectory.Member member(PersonCohort cohort,
                                                   List<PartyPersonnelDirectory.StageExperience> history) {
        return new PartyPersonnelDirectory.Member("p", "membership", "org", "example", "****01", "001",
                null, "FULL_PARTY_MEMBER", 2023, cohort, LocalDate.of(2025, 6, 15), history,
                List.of(), false, false, List.of("READ"));
    }

    @Test
    void absentReviewStaysOutOfHistoricalCommandDigestAndStrictParsingIsPreserved() {
        String original = """
                {"reason":"r","verificationReference":"v","confirmSource":true,"planId":"p","skipRows":[]}""";
        var command = PersonnelRequestBody.body(original.getBytes(StandardCharsets.UTF_8), RosterImportCommand.class);
        assertEquals(new RosterImportCommand("r", "v", true, "p"), command);
        assertEquals(original, PersonnelValues.encode(command));
        assertThrows(ContractProblemException.class, () -> PersonnelRequestBody.body(
                original.replace("true", "1").getBytes(StandardCharsets.UTF_8), RosterImportCommand.class));
        assertThrows(ContractProblemException.class, () -> PersonnelRequestBody.body(
                original.replace("{", "{\"planId\":\"other\",").getBytes(StandardCharsets.UTF_8), RosterImportCommand.class));
    }

    @Test
    void workbookPreviewAndStoredResultsDoNotSharePrivateCells() throws Exception {
        var row = new RosterImportModels.PreviewRow(2, "example", "001", null, "PARTY_ACTIVIST",
                List.of(new RosterImportModels.RowError("studentNumber", "DUPLICATE")), null, null,
                null, null, null, null);
        var preview = new RosterImportModels.PreviewPage(List.of(row), 1, 20, 1, Instant.EPOCH,
                "import", "2", 1, 1, "plan", Instant.EPOCH, null);
        var shown = http.valueToTree(RosterResponseMapper.preview(preview));
        assertEquals("001", shown.at("/items/0/studentNumber").textValue());
        assertTrue(shown.get("totalItems").isIntegralNumber());
        assertFalse(shown.has("review"));
        assertFalse(shown.at("/items/0/errors/0").has("reason"));

        String saved = """
                {"items":[{"sequence":2,"organizationId":"org","actions":["SKIP"],"matchOutcome":"UNRESOLVED",
                  "decision":"SKIP","issue":"INVALID_ROW","source":{"realName":"example","studentNumberMasked":"****01"}}],
                 "page":1,"pageSize":1,"totalItems":1,
                 "totals":{"created":0,"reused":0,"corrected":0,"joined":0,"removed":0,"unchanged":0,"skipped":1}}
                """;
        var recovered = PersonnelValues.decode(saved, RosterImportResults.class);
        var history = http.valueToTree(RosterResponseMapper.results(recovered));
        assertEquals(http.readTree(saved), history);
        assertFalse(history.at("/items/0/source").has("studentNumber"));
        assertFalse(history.has("rosterConclusion"));
    }

    @Test
    void mappingZeroIsOnlyOmittedOnTheWireAndPlanEvidenceRetainsTypedChanges() {
        var mapping = new RosterWorkbookModels.Mapping(1, 1, new RosterWorkbookModels.Columns(1, 2, 0, 3), List.of());
        var batch = new RosterImportBatch("import", "org", "source", "PREVIEW_READY", List.of(), "2", Instant.EPOCH,
                1, 0, null, mapping, "namespace", "AVAILABLE", Instant.EPOCH, "plan", Instant.EPOCH);
        var stored = PersonnelValues.tree(PersonnelValues.encode(batch)).at("/mapping/columns/majorClass");
        assertTrue(stored.isInt());
        assertEquals(0, stored.intValue());
        assertFalse(http.valueToTree(RosterResponseMapper.rosterImport(batch)).at("/mapping/columns").has("majorClass"));

        var changes = new LinkedHashMap<String, String>();
        changes.put("admissionYear", "2023");
        changes.put("majorClass", null);
        var effect = new PartyPersonnelEffect(1, "org", null, "example",
                List.of("CORRECT"), List.of("admissionYear", "majorClass"), changes);
        var signed = PersonnelValues.tree(PersonnelValues.encode(effect));
        var projected = http.valueToTree(PartyPersonnelResponses.Effect.from(effect));
        assertEquals(signed, projected);
        assertTrue(projected.at("/changes/admissionYear").isInt());
        assertTrue(projected.at("/changes/majorClass").isNull());
    }
}
