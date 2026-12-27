package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.entity.ActivityRegistration;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ActivityRegistrationExactReadTest {
    private final CurrentAuthorization authorization = mock(CurrentAuthorization.class);
    private final ActivityMapper activities = mock(ActivityMapper.class);
    private final ActivityRegistrationMapper registrations = mock(ActivityRegistrationMapper.class);
    private final ActivityRegistrationForms forms = mock(ActivityRegistrationForms.class);
    private final ActivityRegistrationRecords records = mock(ActivityRegistrationRecords.class);
    private final ActivityRegistrationReports reports = new ActivityRegistrationReports(
            authorization, activities, registrations, forms, records);
    private final Activity activity = Activity.builder().id(2L).formSchema("{}").build();

    @Test void exactReadUsesActorAndBothIdsWithoutPageOrCount() {
        var row = new ActivityRegistration();
        var details = new ActivityRegistrationDetails();
        when(activities.selectRegistrationActivity(2L)).thenReturn(activity);
        when(forms.hasPlatformForm(activity)).thenReturn(true);
        when(registrations.findAdminContract(2L, 3L)).thenReturn(row);
        when(records.adminDetails(eq(List.of(row)), any())).thenReturn(List.of(details));

        assertSame(details, reports.getAdminContract(7L, 2L, 3L));
        var ordered = inOrder(authorization, activities, forms, registrations, records);
        ordered.verify(authorization).requireActivityRegistrationRead(7L);
        ordered.verify(activities).selectRegistrationActivity(2L);
        ordered.verify(forms).hasPlatformForm(activity);
        ordered.verify(registrations).findAdminContract(2L, 3L);
        ordered.verify(records).adminDetails(eq(List.of(row)), any());
        verifyNoMoreInteractions(registrations);
    }

    @Test void noReadPermissionDoesNotLookUpExistence() {
        var denied = ContractProblemException.forbidden("no registration read");
        doThrow(denied).when(authorization).requireActivityRegistrationRead(7L);
        assertSame(denied, assertThrows(ContractProblemException.class,
                () -> reports.getAdminContract(7L, 2L, 3L)));
        verifyNoInteractions(activities, registrations, forms, records);
    }

    @Test void absentOrNonPlatformFormAndUnmatchedRecordAreNotFound() {
        assertEquals(404, assertThrows(ContractProblemException.class,
                () -> reports.getAdminContract(7L, 2L, 3L)).getStatus().value());
        when(activities.selectRegistrationActivity(2L)).thenReturn(activity);
        assertEquals(404, assertThrows(ContractProblemException.class,
                () -> reports.getAdminContract(7L, 2L, 3L)).getStatus().value());
        verifyNoInteractions(registrations, records);
        when(forms.hasPlatformForm(activity)).thenReturn(true);
        assertEquals(404, assertThrows(ContractProblemException.class,
                () -> reports.getAdminContract(7L, 2L, 3L)).getStatus().value());
        verify(registrations).findAdminContract(2L, 3L);
        verifyNoInteractions(records);
    }
}
