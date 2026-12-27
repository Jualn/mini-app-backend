package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.CreditRule;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Item;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ServiceCreditSummariesTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final ServiceHoursMapper store = mock(ServiceHoursMapper.class);
    private final ServiceHoursAuthorization access = mock(ServiceHoursAuthorization.class);
    private final ServiceSchedule schedule = new ServiceSchedule(store, access, null, null, json);
    private final String credit = """
        {"enabled":true,"revisions":[{"planId":"p1","revisionId":"r1"},
        {"planId":"p2","revisionId":"r2","project":"CUSTOM_VOL"},
        {"planId":"p3","revisionId":"r3"},{"planId":"p4","revisionId":"r4"}]}
        """;

    private CreditRule row(String p, String r, String org, String policy) {
        return new CreditRule(p,r,org,"Historical rule",LocalDate.of(2026,1,1),policy,"RETIRED");
    }
    private void item(String category, Set<String> organizations) {
        when(store.item("item",false)).thenReturn(new Item("item","org",category,"Event",1L,"ACTIVE",LocalDateTime.of(2026,1,1,0,0)));
        when(access.read(eq(7L),any(ServiceHoursAuthorization.Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,organizations));
    }
    @Test void detailsReadExactHistoricalVolunteerRulesAfterAuthorization() {
        item("VOLUNTEERING",Set.of("org"));
        when(store.credit("item")).thenReturn(credit);
        when(store.boundCreditRules("org",List.of("r1","r2","r3","r4"))).thenReturn(List.of(
            row("p2","r2","org","""
                {"rules":[{"project":"CUSTOM_VOL","kind":"FIXED_PER_COMPLETION","source":"VOLUNTEERING","name":"Completion","points":"2.50"}]}
                """),
            row("p1","r1","org","""
                {"rules":[{"project":"VOLUNTEERING","kind":"AGGREGATE_MINUTES","minutesPerPoint":120}]}
                """),
            row("p3","r3","other","""
                {"rules":[{"project":"VOLUNTEERING","kind":"AGGREGATE_MINUTES","minutesPerPoint":5}]}
                """),
            row("p4","r4","org","""
                {"rules":[{"project":"VOLUNTEERING","kind":"AGGREGATE_MINUTES","source":"DUTY_SERVICE","minutesPerPoint":5}]}
                """)));
        var result = schedule.item(7L,"item").creditRuleSummaries();
        assertEquals(List.of("AVAILABLE","AVAILABLE","UNAVAILABLE","UNAVAILABLE"),result.stream().map(r->r.get("status")).toList());
        assertEquals("Historical rule",result.get(0).get("displayName"));
        assertEquals(120,((Map<?,?>)result.get(0).get("rule")).get("minutesPerPoint"));
        assertEquals("2.50",((Map<?,?>)result.get(1).get("rule")).get("points"));
        assertFalse(result.get(2).containsKey("rule"));
        verify(store,times(1)).boundCreditRules("org",List.of("r1","r2","r3","r4"));
    }
    @Test void deniedItemDoesNotReadAnyRuleOrBinding() {
        item("VOLUNTEERING",Set.of("other"));
        assertThrows(ContractProblemException.class,()->schedule.item(7L,"item"));
        verify(store,never()).credit(anyString());
        verify(store,never()).boundCreditRules(anyString(),anyList());
    }
    @Test void disabledItemHasEmptySummaryWithoutPolicyQuery() {
        item("VOLUNTEERING",Set.of("org"));
        when(store.credit("item")).thenReturn("{\"enabled\":false}");
        assertEquals(List.of(),schedule.item(7L,"item").creditRuleSummaries());
        verify(store,never()).boundCreditRules(anyString(),anyList());
    }
    @Test void socialPracticeProjectsOnlyRealPerOccurrenceParameters() throws Exception {
        var refs=json.readTree("""
            {"enabled":true,"revisions":[{"planId":"p1","revisionId":"r1"}]}
            """);
        when(store.boundCreditRules("org",List.of("r1"))).thenReturn(List.of(row("p1","r1","org","""
            {"rules":[{"project":"SOCIAL_PRACTICE","kind":"PER_OCCURRENCE","basePoints":"1.00","thresholdMinutes":120,"minutesPerPoint":60,"maxPoints":"2.00"}]}
            """)));
        var summary=ServiceCreditSummaries.read(store,json,"org","SOCIAL_PRACTICE",refs).get(0);
        assertEquals("AVAILABLE",summary.get("status"));
        assertEquals("2.00",((Map<?,?>)summary.get("rule")).get("maxPoints"));
    }
}
