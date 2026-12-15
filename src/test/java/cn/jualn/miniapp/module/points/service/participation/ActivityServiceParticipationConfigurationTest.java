package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.CreditRevisionReference;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.CreditSelection;
import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;
import java.util.List;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActivityServiceParticipationConfigurationTest {
    @Test
    void activityItemRequiresExplicitBooleanCreditConfiguration() {
        var store = mock(ServiceHoursMapper.class);
        var service = new ActivityServiceParticipationService(store, mock(CurrentAuthorization.class),
                mock(ServiceHoursAuthorization.class), mock(PersonBusinessScopes.class), new ObjectMapper());
        when(store.credit("enabled")).thenReturn("{\"enabled\":true}");
        when(store.credit("disabled")).thenReturn("{\"enabled\":false}");
        when(store.credit("malformed")).thenReturn("{\"enabled\":\"false\"}");

        assertTrue(service.creditEnabled("enabled"));
        assertFalse(service.creditEnabled("disabled"));
        for (var item : java.util.List.of("missing", "malformed"))
            assertEquals(503, assertThrows(ContractProblemException.class, () -> service.creditEnabled(item))
                    .getStatus().value());
    }

    @Test
    void preservesPersistedFieldPresenceAndRevisionOrder() throws Exception {
        var json = new ObjectMapper();
        var expected = json.readTree("""
                {"enabled":true,"revisions":[
                  {"planId":"p2","revisionId":"r2"},
                  {"planId":"p1","revisionId":"r1","project":"VOLUNTEERING"}]}
                """);
        var selection = new CreditSelection(true, List.of(
                new CreditRevisionReference("p2", "r2", null),
                new CreditRevisionReference("p1", "r1", "VOLUNTEERING")));
        assertEquals(expected, json.readTree(ServiceCreditChanges.activityCreditJson(json, selection)));
        assertEquals(json.readTree("{\"enabled\":false}"), json.readTree(
                ServiceCreditChanges.activityCreditJson(json, new CreditSelection(false, List.of()))));
    }
}
