package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.person.api.OrganizationFact;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper.*;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Command;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static cn.jualn.miniapp.module.points.service.hours.DutyPlanRules.*;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;

class DutyPlansTest {
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    private final DutyPlanMapper plans=mock(DutyPlanMapper.class);
    private final ServiceHoursMapper store=mock(ServiceHoursMapper.class);
    private final PersonBusinessScopes people=mock(PersonBusinessScopes.class);
    private final ServiceHoursAuthorization authorization=mock(ServiceHoursAuthorization.class);
    private final DutyPlans service=new DutyPlans(plans,store,authorization,people,json);
    private final LocalDateTime now=LocalDateTime.of(2026,12,22,0,0);
    private ObjectNode config() throws Exception {
        return (ObjectNode)json.readTree("""
                {"title":"Office","location":"Room 1","period":{"from":"2026-12-23","through":"2027-01-10"},
                 "rotation":"ROTATE","groups":[{"groupId":"a","name":"A","personIds":["a1"]},{"groupId":"b","name":"B","personIds":["b1"]}],
                 "slots":[{"slotId":"wed","weekday":3,"startsAt":"08:30","endsAt":"09:30","groupId":"a"},
                          {"slotId":"thu","weekday":4,"startsAt":"08:30","endsAt":"09:30","groupId":"b"}],
                 "attendanceRule":{"mode":"FIXED","minutes":60},"attendanceMethod":"MANUAL","attendancePersonIds":[],"credit":{"enabled":false}}
                """);
    }
    @Test void detailReturnsOnlySelectedHistoricalRulesInConfigurationOrder() throws Exception {
        var c=config();
        c.set("credit",json.readTree("""
                {"enabled":true,"revisions":[{"planId":"p1","revisionId":"r1"},
                 {"planId":"p2","revisionId":"r2","project":"CUSTOM_DUTY"},
                 {"planId":"p3","revisionId":"r3"},{"planId":"p4","revisionId":"r4"}]}
                """));
        var p=new Plan("plan","org",null,"DRAFT",1,c.toString(),now);
        fixtures(p);
        when(plans.plan("plan",false)).thenReturn(p);
        when(authorization.read(eq(7L),any(ServiceHoursAuthorization.Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
        when(store.boundCreditRules("org",List.of("r1","r2","r3","r4"))).thenReturn(List.of(
                new ServiceHoursMapper.CreditRule("p2","r2","org","Fixed",LocalDate.of(2026,1,1),
                        "{\"rules\":[{\"project\":\"CUSTOM_DUTY\",\"source\":\"DUTY_SERVICE\",\"kind\":\"FIXED_PER_COMPLETION\",\"name\":\"Duty\",\"points\":\"1.25\"}]}","RETIRED"),
                new ServiceHoursMapper.CreditRule("p1","r1","org","Minutes",LocalDate.of(2026,1,1),
                        "{\"rules\":[{\"project\":\"DUTY_SERVICE\",\"kind\":\"AGGREGATE_MINUTES\",\"minutesPerPoint\":60}],\"private\":\"hidden\"}","RETIRED"),
                new ServiceHoursMapper.CreditRule("p3","r3","foreign","Hidden",LocalDate.of(2026,1,1),"{}","ACTIVE"),
                new ServiceHoursMapper.CreditRule("wrong","r4","org","Hidden",LocalDate.of(2026,1,1),"{}","ACTIVE")));
        var summaries=json.valueToTree(service.get(7L,"plan")).path("creditRuleSummaries");
        assertEquals(4,summaries.size());
        assertEquals("DUTY_SERVICE",summaries.get(0).path("project").asText());
        assertEquals("Minutes",summaries.get(0).path("displayName").asText());
        assertEquals(60,summaries.get(0).path("rule").path("minutesPerPoint").asInt());
        assertEquals("1.25",summaries.get(1).path("rule").path("points").asText());
        for(int i=2;i<4;i++) {
            assertEquals("UNAVAILABLE",summaries.get(i).path("status").asText());
            assertFalse(summaries.get(i).has("displayName"));
            assertFalse(summaries.get(i).has("rule"));
        }
        verify(store,times(1)).boundCreditRules("org",List.of("r1","r2","r3","r4"));
        verify(store,never()).creditRule(anyString());
    }

    @Test void activeDetailUsesCurrentServiceItemBindingsRatherThanOriginalDraft() throws Exception {
        var p=new Plan("plan","org","item","ACTIVE",2,config().toString(),now);
        fixtures(p);
        when(plans.plan("plan",false)).thenReturn(p);
        when(store.item("item",false)).thenReturn(new ServiceHoursMapper.Item("item","org","DUTY_SERVICE","Office",null,"ACTIVE",now));
        when(store.credit("item")).thenReturn("{\"enabled\":true,\"revisions\":[{\"planId\":\"p\",\"revisionId\":\"r\"}]}");
        when(authorization.read(eq(7L),any(ServiceHoursAuthorization.Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
        when(store.boundCreditRules("org",List.of("r"))).thenReturn(List.of());
        var detail=json.valueToTree(service.get(7L,"plan"));
        assertTrue(detail.path("configuration").path("credit").path("enabled").asBoolean());
        assertEquals("r",detail.path("creditRuleSummaries").get(0).path("revisionId").asText());
        assertEquals("UNAVAILABLE",detail.path("creditRuleSummaries").get(0).path("status").asText());
    }
    @Test void disabledDetailDoesNotReadRulesAndUnauthorizedDetailCannotDisclose() throws Exception {
        var p=new Plan("plan","org",null,"DRAFT",1,config().toString(),now);
        fixtures(p);
        when(plans.plan("plan",false)).thenReturn(p);
        when(authorization.read(eq(7L),any(ServiceHoursAuthorization.Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("other")));
        assertEquals(List.of(),service.get(7L,"plan").get("creditRuleSummaries"));
        assertThrows(RuntimeException.class,()->service.get(7L,"plan"));
        verify(store,never()).boundCreditRules(anyString(),anyList());
    }
    @Test void shanghaiWeekRotationUsesFirstWeekAndStableSlots() throws Exception {
        var d=decode(config());var rows=expand(d);
        assertEquals(6,rows.size());
        assertEquals(LocalDateTime.of(2026,12,23,0,30),rows.get(0).starts());
        assertEquals(List.of("a1"),rows.get(0).people());
        assertEquals(List.of("b1"),rows.get(1).people());
        assertEquals("wed",rows.get(2).key().slotId());
        assertEquals(List.of("b1"),rows.get(2).people());
        assertEquals(List.of("a1"),rows.get(4).people());
        assertFalse(overlap(d));
    }
    @Test void rejectsDuplicateMembersAndOvernightClockBeforeMaterialization() throws Exception {
        var c=config();
        ((ObjectNode)c.path("groups").get(1)).putArray("personIds").add("a1");
        assertThrows(RuntimeException.class,()->decode(c));
        var d=config();
        ((ObjectNode)d.path("slots").get(0)).put("endsAt","07:59");
        assertThrows(RuntimeException.class,()->decode(d));
    }
    @Test void overlapAndExpansionBoundsAreObservable() throws Exception {
        var c=config();
        ((ObjectNode)c.path("slots").get(1)).put("weekday",3);
        assertTrue(overlap(decode(c)));
        ((ObjectNode)c.path("period")).put("through","2028-01-01");
        assertThrows(RuntimeException.class,()->decode(c));
    }
    private void fixtures(Plan plan) {
        when(plans.plan(plan.id(),true)).thenReturn(plan);
        when(store.now()).thenReturn(now);
        when(authorization.begin(7L)).thenReturn(mock(Decision.class));
        when(people.organizationFact("org")).thenReturn(new OrganizationFact("org","Office org","ACTIVE"));
        when(people.verifiedCurrentMembers(eq("org"),anyList(),eq(now))).thenAnswer(x->new HashSet<>(x.getArgument(1)));
        when(people.personNames(anyList())).thenReturn(Map.of("a1","Alice","b1","Bob"));
        when(plans.occurrences(eq(plan.id()),isNull(),isNull(),isNull(),isNull())).thenReturn(List.of());
        var fingerprints=new HashMap<String,String>();
        doAnswer(x->{fingerprints.put(x.getArgument(4),x.getArgument(5));return null;})
                .when(store).claim(eq(7L),eq("ADMIN"),anyString(),anyString(),anyString(),anyString());
        when(store.lockReceipt(eq(7L),eq("ADMIN"),anyString(),anyString(),anyString()))
                .thenAnswer(x->new Command(fingerprints.get(x.getArgument(4)),null));
    }
    @Test void previewDoesNotMaterializeThenApplyCreatesOneItemAndBoundedExistingFacts() throws Exception {
        var p=new Plan("plan","org",null,"DRAFT",1,config().toString(),now);
        fixtures(p);
        var req=json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"ACTIVATE\"}}");
        JsonNode preview=service.preview(7L,"plan","preview-key",req);
        assertTrue(preview.path("canApply").asBoolean());
        assertEquals(6,preview.path("added").asInt());
        var summary=preview.path("activationSummary");
        assertEquals(2,summary.path("scheduledPeopleCount").intValue());
        assertTrue(summary.path("scheduledPeopleCount").isIntegralNumber());
        assertEquals(0,summary.path("unassignedPeopleCount").intValue());
        assertEquals(0,summary.path("skippedBeforeActivationCount").intValue());
        var first=summary.path("firstScheduledOccurrence");
        assertEquals("2026-12-23",first.path("date").asText());
        assertEquals(OffsetDateTime.parse("2026-12-23T08:30:00+08:00"),OffsetDateTime.parse(first.path("startsAt").asText()));
        assertEquals(OffsetDateTime.parse("2026-12-23T09:30:00+08:00"),OffsetDateTime.parse(first.path("endsAt").asText()));
        assertEquals("Room 1",first.path("location").asText());
        assertEquals("A",first.path("groupName").asText());
        assertEquals(1,first.path("participantCount").intValue());
        assertEquals(json.valueToTree(List.of("a1")),first.path("personIds"));
        verify(store,never()).insertItem(any(),anyLong());
        verify(plans,never()).insertSessions(anyList(),anyLong());
        verify(plans,never()).insertChangeHistory(any());
        var previewCaptor=org.mockito.ArgumentCaptor.forClass(Preview.class);
        verify(plans).insertPreview(previewCaptor.capture());
        when(plans.preview(previewCaptor.getValue().id())).thenReturn(previewCaptor.getValue());
        when(plans.updatePlan(any(),eq(1L))).thenReturn(1);
        when(store.credit(anyString())).thenReturn("{\"enabled\":false}");
        var body=json.createObjectNode().put("previewId",preview.path("previewId").asText());
        var response=service.apply(7L,"plan","apply-key",body);
        assertEquals("ACTIVE",response.path("status").asText());
        assertEquals("2",response.path("version").asText());
        verify(store).insertItem(any(),eq(7L));
        verify(plans).insertSessions(argThat(rows->rows.size()==6&&rows.stream().allMatch(x->x.starts()==null)),eq(7L));
        verify(plans).insertParticipants(argThat(rows->rows.size()==6),eq(7L));
        verify(plans).insertSessionFacts(argThat(rows->rows.size()==6&&rows.stream().allMatch(x->x.endsAt().isAfter(x.startsAt()))));
        verify(plans).insertChangeHistory(argThat(row->row.actor()==7L&&row.previousVersion()==1L&&row.version()==2L
                &&row.changeType().equals("ACTIVATE")&&row.summary().contains("\"added\":6")));
        verify(authorization,atLeastOnce()).requireWrite(any(),eq("org"),eq(SERVICE_ITEM_MANAGE),eq(DUTY_COORDINATE));
        verify(authorization,atLeastOnce()).requireWrite(any(),eq("org"),eq(SERVICE_ROSTER_MANAGE),eq(DUTY_COORDINATE));
    }
    @Test void discardDraftPreservesDefinitionAndHistoryAndReplaysOriginalReceipt() throws Exception {
        var p=new Plan("plan","org",null,"DRAFT",1,config().toString(),now);
        fixtures(p);
        when(people.personNames(anyList())).thenReturn(Map.of());
        var req=json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"DISCARD\"}}");
        var preview=service.preview(7L,"plan","discard-preview",req);
        assertTrue(preview.path("canApply").asBoolean());
        for(String key:List.of("added","changed","cancelled","retained")) assertEquals(0,preview.path(key).intValue());
        assertTrue(preview.path("sample").isEmpty());
        assertTrue(preview.path("blockers").isEmpty());
        assertFalse(preview.has("activationSummary"));
        assertFalse(preview.has("conflicts"));
        var capture=org.mockito.ArgumentCaptor.forClass(Preview.class);
        verify(plans).insertPreview(capture.capture());
        when(plans.preview(capture.getValue().id())).thenReturn(capture.getValue());
        when(plans.updatePlan(any(),eq(1L))).thenReturn(1);
        var body=json.createObjectNode().put("previewId",capture.getValue().id());
        var result=service.apply(7L,"plan","discard-apply",body);
        assertEquals("DISCARDED",result.path("status").asText());
        assertEquals("2",result.path("version").asText());
        assertEquals(config(),result.path("configuration"));
        assertFalse(result.has("itemId"));
        var changed=org.mockito.ArgumentCaptor.forClass(Plan.class);
        verify(plans).updatePlan(changed.capture(),eq(1L));
        var updated=changed.getValue();
        assertNull(updated.itemId());
        assertEquals("DISCARDED",service.status(updated,decode(config()),now.plusYears(1)));
        verify(plans).insertChangeHistory(argThat(row->row.actor()==7L&&row.previousVersion()==1L&&row.version()==2L&&row.changeType().equals("DISCARD")&&row.summary().contains("\"added\":0")));
        var fingerprint=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(store).claim(eq(7L),eq("ADMIN"),eq("apply-duty-plan"),eq("plan"),eq("discard-apply"),fingerprint.capture());
        when(plans.plan("plan",true)).thenReturn(updated);
        when(store.lockReceipt(7L,"ADMIN","apply-duty-plan","plan","discard-apply")).thenReturn(new Command(fingerprint.getValue(),result.toString()));
        assertEquals(result,service.apply(7L,"plan","discard-apply",body));
        assertThrows(RuntimeException.class,()->service.preview(7L,"plan","discard-new",json.readTree("{\"expectedVersion\":\"2\",\"change\":{\"type\":\"DISCARD\"}}")));
        assertThrows(RuntimeException.class,()->service.preview(7L,"plan","activate-new",json.readTree("{\"expectedVersion\":\"2\",\"change\":{\"type\":\"ACTIVATE\"}}")));
        verify(plans,times(1)).updatePlan(any(),anyLong());
        verify(plans,times(1)).insertChangeHistory(any());
        verify(people,never()).verifiedCurrentMembers(anyString(),anyList(),any());
        verify(store,never()).creditRule(anyString());
        verify(plans,never()).occurrences(anyString(),any(),any(),any(),any());
        verify(plans,never()).conflicts(anyString(),anyString());
        verify(store,never()).insertItem(any(),anyLong());
        verify(plans,never()).insertSessions(anyList(),anyLong());
        verify(plans,never()).insertParticipants(anyList(),anyLong());
        verify(plans,never()).putOccurrences(anyList());
        verify(authorization,atLeastOnce()).requireWrite(any(),eq("org"),eq(SERVICE_ITEM_MANAGE),eq(DUTY_COORDINATE));
        verify(authorization,atLeastOnce()).requireWrite(any(),eq("org"),eq(SERVICE_ROSTER_MANAGE),eq(DUTY_COORDINATE));
    }

    @Test void previewBoundToActorAndVersionCannotApplyAfterChange() throws Exception {
        var p=new Plan("plan","org",null,"DRAFT",1,config().toString(),now);
        fixtures(p);
        when(plans.preview("stale")).thenReturn(new Preview("stale","plan",7L,0,"{}", "x",true,now.plusMinutes(1)));
        assertThrows(RuntimeException.class,()->service.apply(7L,"plan","a",json.createObjectNode().put("previewId","stale")));
        when(plans.preview("foreign")).thenReturn(new Preview("foreign","plan",8L,1,"{}", "x",true,now.plusMinutes(1)));
        assertThrows(RuntimeException.class,()->service.apply(7L,"plan","b",json.createObjectNode().put("previewId","foreign")));
        verify(plans,never()).updatePlan(any(),anyLong());
    }
    @Test void crossPlanConflictIsAdvisoryButChangedEvidenceInvalidatesConfirmationWithoutDisclosure() throws Exception {
        var p=new Plan("plan","org",null,"DRAFT",1,config().toString(),now);
        fixtures(p);
        when(authorization.availableScope(any(),any(ServiceHoursAuthorization.Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
        when(plans.conflicts(anyString(),anyString())).thenReturn(
                List.of(new ConflictMatch(1,1,"proof-one","other-plan","foreign","Private title","Private location")),
                List.of(new ConflictMatch(1,1,"proof-two","other-plan","foreign","Private title","Private location")));
        var req=json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"ACTIVATE\"}}");
        var preview=service.preview(7L,"plan","preview",req);
        assertTrue(preview.path("canApply").asBoolean());
        assertEquals(1,preview.path("conflicts").path("conflictCount").asInt());
        assertEquals("a1",preview.path("conflicts").path("conflicts").get(0).path("personId").asText());
        assertFalse(preview.toString().contains("Private"));
        assertFalse(preview.toString().contains("other-plan"));
        var capture=org.mockito.ArgumentCaptor.forClass(Preview.class);
        verify(plans).insertPreview(capture.capture());
        when(plans.preview(capture.getValue().id())).thenReturn(capture.getValue());
        assertThrows(RuntimeException.class,()->service.apply(7L,"plan","apply",json.createObjectNode().put("previewId",preview.path("previewId").asText())));
        verify(plans,never()).insertSessions(anyList(),anyLong());
        verify(plans,never()).insertChangeHistory(any());
    }

    @Test void ineligibleBlockerLocatesActualSubmittedPeopleAndGroups() throws Exception {
        var p=new Plan("plan","org",null,"DRAFT",1,config().toString(),now);
        fixtures(p);
        when(people.verifiedCurrentMembers(eq("org"),anyList(),eq(now))).thenReturn(Set.of("a1"));
        when(people.personNames(anyList())).thenReturn(Map.of());
        var preview=service.preview(7L,"plan","preview",json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"ACTIVATE\"}}"));
        assertFalse(preview.path("canApply").asBoolean());
        var blocker=preview.path("blockers").get(0);
        assertEquals("PERSON_INELIGIBLE",blocker.path("code").asText());
        assertEquals(2,blocker.path("affectedCount").asInt());
        assertEquals("a",blocker.path("affectedPeople").get(0).path("groupId").asText());
        assertEquals("NAME_UNAVAILABLE",blocker.path("affectedPeople").get(0).path("reasonCode").asText());
        assertEquals("NOT_CURRENT_MEMBER",blocker.path("affectedPeople").get(1).path("reasonCode").asText());
        // The failed name lookup may empty the display projection, but cannot change
        // the intended schedule identities in a blocked activation preview.
        var summary=preview.path("activationSummary");
        assertEquals(2,summary.path("scheduledPeopleCount").intValue());
        assertEquals(0,summary.path("unassignedPeopleCount").intValue());
        assertEquals(1,summary.path("firstScheduledOccurrence").path("participantCount").intValue());
        assertEquals(json.valueToTree(List.of("a1")),summary.path("firstScheduledOccurrence").path("personIds"));
        assertEquals(0,preview.path("sample").get(0).path("participantCount").intValue());
        verify(plans,never()).conflicts(anyString(),anyString());
    }

    @Test void firstScheduledOccurrenceReturnsEveryPersonInEvaluatedOrderAtCapacity() throws Exception {
        var c=config();
        c.put("rotation","FIXED");
        ((com.fasterxml.jackson.databind.node.ArrayNode)c.path("groups")).remove(1);
        ((com.fasterxml.jackson.databind.node.ArrayNode)c.path("slots")).remove(1);
        var ids=((ObjectNode)c.path("groups").get(0)).putArray("personIds");
        var expected=new ArrayList<String>();
        var names=new HashMap<String,String>();
        for(int i=100;i>=1;i--) {
            var person="p"+i;
            ids.add(person);
            expected.add(person);
            names.put(person,"Person "+i);
        }
        fixtures(new Plan("plan","org",null,"DRAFT",1,c.toString(),now));
        when(people.personNames(anyList())).thenReturn(names);
        var req=json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"ACTIVATE\"}}");
        var preview=service.preview(7L,"plan","preview",req);
        assertTrue(preview.path("canApply").asBoolean());
        var first=preview.path("activationSummary").path("firstScheduledOccurrence");
        assertEquals(100,first.path("participantCount").intValue());
        assertEquals(json.valueToTree(expected),first.path("personIds"));
        assertEquals(5,preview.path("sample").get(0).path("peoplePreview").size());
        verify(people,times(1)).personNames(expected);
        verify(plans,never()).insertSessions(anyList(),anyLong());
    }

    @Test void activationSummaryUsesFullSchedulePastCutoffAndNotSample() throws Exception {
        var c=config();
        c.put("rotation","FIXED");
        ((ObjectNode)c.path("period")).put("from","2026-06-01").put("through","2026-12-31");
        ((com.fasterxml.jackson.databind.node.ArrayNode)c.path("slots")).remove(1);
        var p=new Plan("plan","org",null,"DRAFT",1,c.toString(),now);
        fixtures(p);
        var cutoff=LocalDateTime.of(2026,12,23,0,30); // Shanghai 08:30, exactly the slot start
        when(store.now()).thenReturn(cutoff);
        when(people.verifiedCurrentMembers(eq("org"),anyList(),eq(cutoff)))
                .thenAnswer(x->new HashSet<>(x.getArgument(1)));
        var req=json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"ACTIVATE\"}}");
        var preview=service.preview(7L,"plan","preview",req);
        assertTrue(preview.path("canApply").asBoolean());
        assertEquals(1,preview.path("added").intValue());
        assertEquals(20,preview.path("sample").size());
        preview.path("sample").forEach(row->assertEquals("SKIPPED",row.path("status").asText()));
        var summary=preview.path("activationSummary");
        assertTrue(summary.path("scheduledPeopleCount").isIntegralNumber());
        assertTrue(summary.path("unassignedPeopleCount").isIntegralNumber());
        assertTrue(summary.path("skippedBeforeActivationCount").isIntegralNumber());
        assertEquals(1,summary.path("scheduledPeopleCount").intValue());
        assertEquals(1,summary.path("unassignedPeopleCount").intValue());
        assertEquals(30,summary.path("skippedBeforeActivationCount").intValue());
        var first=summary.path("firstScheduledOccurrence");
        assertEquals("2026-12-30",first.path("date").asText());
        assertEquals("A",first.path("groupName").asText());
        assertEquals(1,first.path("participantCount").intValue());
        assertEquals(json.valueToTree(List.of("a1")),first.path("personIds"));
        assertFalse(first.has("peoplePreview"));
        assertFalse(first.has("sessionId"));
        verify(plans).occurrences("plan",null,null,null,null);
        verify(people).personNames(List.of("a1"));
        verify(plans,never()).insertSessions(anyList(),anyLong());
    }

    @Test void activationSummaryOmitsFirstWhenAllPlannedSlotsHaveStarted() throws Exception {
        var p=new Plan("plan","org",null,"DRAFT",1,config().toString(),now);
        fixtures(p);
        when(store.now()).thenReturn(LocalDateTime.of(2027,1,11,0,0));
        var req=json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"ACTIVATE\"}}");
        var preview=service.preview(7L,"plan","preview",req);
        assertFalse(preview.path("canApply").asBoolean());
        assertEquals("NO_FUTURE_OCCURRENCE",preview.path("blockers").get(0).path("code").asText());
        var summary=preview.path("activationSummary");
        assertEquals(0,summary.path("scheduledPeopleCount").intValue());
        assertEquals(2,summary.path("unassignedPeopleCount").intValue());
        assertEquals(6,summary.path("skippedBeforeActivationCount").intValue());
        assertFalse(summary.has("firstScheduledOccurrence"));
    }

    @Test void activationSummaryIsAbsentWhenExpansionCannotBeCompleteOrChangeIsNotActivation() throws Exception {
        var c=config();
        ((ObjectNode)c.path("period")).put("from","2026-01-01").put("through","2026-12-31");
        var slots=c.putArray("slots");
        for(int day=1;day<=7;day++) for(int slot=0;slot<3;slot++) {
            slots.addObject().put("slotId","s"+day+"-"+slot).put("weekday",day)
                    .put("startsAt","0"+(slot+1)+":00").put("endsAt","0"+(slot+2)+":00").put("groupId","a");
        }
        var p=new Plan("plan","org",null,"DRAFT",1,c.toString(),now);
        fixtures(p);
        var preview=service.preview(7L,"plan","preview",json.readTree("{\"expectedVersion\":\"1\",\"change\":{\"type\":\"ACTIVATE\"}}"));
        assertFalse(preview.path("canApply").asBoolean());
        assertEquals("CAPACITY_EXCEEDED",preview.path("blockers").get(0).path("code").asText());
        assertFalse(preview.has("activationSummary"));

        var edit=json.createObjectNode().put("expectedVersion","1");
        edit.putObject("change").put("type","EDIT").set("configuration",config());
        assertFalse(service.preview(7L,"plan","edit",edit).has("activationSummary"));
    }

    @Test void explicitCheckOnlyExcludesExactEditableTargetAndShowsSingleAuthorizedMatch() throws Exception {
        var p=new Plan("plan","org","item","ACTIVE",1,config().toString(),now);
        fixtures(p);
        when(plans.plan("plan",false)).thenReturn(p);
        var decision=mock(Decision.class);
        when(authorization.decision(7L)).thenReturn(decision);
        var scope=new ServiceHoursAuthorization.Scope(false,Set.of("org"));
        when(authorization.scope(eq(decision),any(ServiceHoursAuthorization.Duty[].class))).thenReturn(scope);
        when(authorization.availableScope(eq(decision),any(ServiceHoursAuthorization.Duty[].class))).thenReturn(scope);
        when(people.now()).thenReturn(now);
        LocalDate date=LocalDate.of(2026,12,23);
        var current=new Occurrence("plan",date,"wed",date.atTime(0,30),date.atTime(1,30),"Room","A","[]","SCHEDULED",null,"session-real",false);
        var locked=new Occurrence("plan",date,"locked",date.atTime(1,30),date.atTime(2,30),"Room","A","[]","SCHEDULED",null,"locked-session",true);
        when(plans.occurrences("plan",null,null,null,null)).thenReturn(List.of(current,locked));
        when(plans.conflicts(anyString(),anyString())).thenReturn(List.of(new ConflictMatch(1,1,"proof","visible","org","Visible","Room")));
        var req=json.readTree("""
            {"organizationId":"org","planId":"plan","assignments":[
            {"date":"2026-12-23","slotId":"wed","startsAt":"08:30","endsAt":"09:30","personIds":["a1"]},
            {"date":"2026-12-23","slotId":"locked","startsAt":"09:30","endsAt":"10:30","personIds":["a1"]}]}
            """);
        var result=service.checkConflicts(7L,req);
        assertEquals(1,result.get("conflictCount"));
        assertTrue(result.toString().contains("Visible"));
        var capture=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(plans).conflicts(capture.capture(),eq("[]"));
        var windows=json.readTree(capture.getValue());
        assertEquals("session-real",windows.get(0).path("excludedSession").asText());
        assertFalse(windows.get(1).has("excludedSession"));
        verify(plans,never()).insertPreview(any());
        verify(plans,never()).insertChangeHistory(any());
    }

    @Test void historicalCauseIsNotInferredFromCurrentPlanStatus() {
        LocalDate d=LocalDate.of(2026,12,23);
        var unknown=new Occurrence("plan",d,"wed",d.atTime(0,30),d.atTime(1,30),"Room","A","[]","SKIPPED",null,null,false);
        assertFalse(service.occurrenceView(unknown,"PAUSED",now).containsKey("skipReason"));
        var known=new Occurrence("plan",d,"wed",d.atTime(0,30),d.atTime(1,30),"Room","A","[]","CANCELLED",null,null,false,"PLAN_ENDED");
        assertEquals("PLAN_ENDED",service.occurrenceView(known,"ENDED",now).get("skipReason"));
    }
}
