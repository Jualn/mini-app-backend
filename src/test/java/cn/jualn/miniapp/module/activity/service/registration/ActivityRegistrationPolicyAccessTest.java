package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ActivityRegistrationPolicyAccessTest {
    private final ActivityParticipationMapper management = mock(ActivityParticipationMapper.class);
    private final ActivityMapper activities = mock(ActivityMapper.class);
    private final CurrentAuthorization authorization = mock(CurrentAuthorization.class);
    private final PersonBusinessScopes people = mock(PersonBusinessScopes.class);
    private final ObjectMapper json = new ObjectMapper();
    private final ActivityRegistrationPolicyService policies = new ActivityRegistrationPolicyService(
            mock(ActivityVisibility.class), new ActivityParticipationManagement(management,
                    mock(ActivityServiceParticipation.class), authorization, people, json), activities, people, json);

    @Test void platformReadRejectsMissingActivityEditBeforeReadingPolicy() {
        var denied = ContractProblemException.forbidden("no activity edit");
        doThrow(denied).when(authorization).require(7L, "ACTIVITY", "activity:edit");
        assertSame(denied, assertThrows(ContractProblemException.class, () -> policies.get(7L, 8L)));
        verifyNoInteractions(activities, people);
    }

    @Test void organizationWriteRequiresExactOrganizationBeforeTakingActivityLock() {
        when(management.management(8L)).thenReturn(new ActivityParticipationMapper.Management(
                8L, "org-A", "PUBLIC", "{}", null, null, null));
        var denied = ContractProblemException.forbidden("no organization access");
        doThrow(denied).when(authorization).requireOrganizationWork(7L, "org-A",
                "ACTIVITY_ORGANIZATION_MANAGE", "ACTIVITY", "activity:organization-manage");
        assertSame(denied, assertThrows(ContractProblemException.class,
                () -> policies.replace(7L, 8L, null, json.createObjectNode().put("mode", "OPEN"))));
        verifyNoInteractions(activities, people);
    }
}
