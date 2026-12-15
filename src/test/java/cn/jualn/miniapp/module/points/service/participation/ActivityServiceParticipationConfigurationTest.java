package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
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
}
