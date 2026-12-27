package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class VolunteerRosterLifecycleTest {
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    private final ServiceHoursMapper store=mock(ServiceHoursMapper.class);
    private final ServiceHoursAuthorization authorization=mock(ServiceHoursAuthorization.class);
    private final PersonBusinessScopes people=mock(PersonBusinessScopes.class);
    private final ActivityServiceAttendanceAccess activities=mock(ActivityServiceAttendanceAccess.class);
    private final ServiceHoursService service=new ServiceHoursService(store,authorization,people,activities,json);
    private final LocalDateTime now=LocalDateTime.of(2026,12,25,0,0);
    private void fixtures(String mode) {
        var day=now.toLocalDate();
        var item=new Item("item","org","VOLUNTEERING","Volunteer",10L,"ACTIVE",now);
        var session=new Session("session","item","Session",day,day,null,"FIXED",60,null,null,"ACTIVE");
        when(store.item(eq("item"),anyBoolean())).thenReturn(item);
        when(store.session(eq("session"),anyBoolean())).thenReturn(session);
        when(store.allocation("item")).thenReturn(mode);
        when(store.managedActivity(10L,"org","item")).thenReturn(true);
        when(authorization.begin(7L)).thenReturn(mock(Decision.class));
        when(store.now()).thenReturn(now);
        var fingerprints=new java.util.HashMap<String,String>();
        doAnswer(call->{fingerprints.put(call.getArgument(4),call.getArgument(5));return null;})
                .when(store).claim(eq(7L),eq("ADMIN"),anyString(),anyString(),anyString(),anyString());
        when(store.lockReceipt(eq(7L),eq("ADMIN"),anyString(),anyString(),anyString()))
                .thenAnswer(call->new Command(fingerprints.get(call.getArgument(4)),null));
    }
    private Participant participant(String state, LocalDateTime checkOut, String record) {
        return new Participant("session","person","Person","ACTIVITY_REGISTRATION",20L,state,null,checkOut,2,record);
    }
    @Test void registrationReleaseRejectsOccurredFactsAndOnlyReleasesUnoccurred() {
        var participation=new cn.jualn.miniapp.module.points.service.participation.ActivityServiceParticipationService(store,
                mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class),authorization,people,json);
        when(store.occurredActivityAssignment(20L)).thenReturn(true,false);
        assertThrows(RuntimeException.class,()->participation.release(20L));
        verify(store,never()).releaseActivityAssignment(20L);
        participation.release(20L);
        verify(store).releaseActivityAssignment(20L);
    }
    @Test void recordHistoryAllowsOnlyMatchingCategoryOrganizationScope() {
        var record=new Recognition("record","session","person","item","Volunteer","Person","org","VOLUNTEERING",now.toLocalDate(),now.toLocalDate(),null,"PARTICIPATION","EFFECTIVE",60,1,"rule",now);
        when(store.record("record")).thenReturn(record);
        when(store.revisions("record")).thenReturn(java.util.List.of());
        when(authorization.read(eq(7L),any(ServiceHoursAuthorization.Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,java.util.Set.of("org")),new ServiceHoursAuthorization.Scope(false,java.util.Set.of("foreign")));
        var queries=new ServiceRecordQueries(store,authorization);
        assertEquals("record",queries.recordHistory(7L,true,"record").record().recordId());
        assertThrows(RuntimeException.class,()->queries.recordHistory(7L,true,"record"));
        verify(authorization,times(2)).read(eq(7L),eq(ServiceHoursAuthorization.Duty.SERVICE_HOURS_RECOGNIZE),eq(ServiceHoursAuthorization.Duty.SERVICE_RECORD_CORRECT),eq(ServiceHoursAuthorization.Duty.SERVICE_RECORD_IMPORT),eq(ServiceHoursAuthorization.Duty.POINTS_HOURS_REPORT),eq(ServiceHoursAuthorization.Duty.VOLUNTEER_COORDINATE));
        verify(store,times(1)).revisions("record");
    }
    @Test void automaticBookingCannotBeRemovedFromRoster() throws Exception {
        fixtures("AUTO_SINGLE");
        when(store.participant("session","person")).thenReturn(participant("ASSIGNED",null,null));
        assertThrows(RuntimeException.class,()->service.removeParticipant(7L,"session","person","remove",json.readTree("{\"expectedVersion\":\"2\"}")));
        verify(store,never()).changeParticipation(any(),anyString(),any(),any());
    }
    @Test void assignCannotRemoveExistingAttendanceOrRecord() throws Exception {
        fixtures("ASSIGN");
        when(store.participant("session","person")).thenReturn(participant("ASSIGNED",now,null),participant("ASSIGNED",null,"record"));
        var body=json.readTree("{\"expectedVersion\":\"2\"}");
        assertThrows(RuntimeException.class,()->service.removeParticipant(7L,"session","person","remove1",body));
        assertThrows(RuntimeException.class,()->service.removeParticipant(7L,"session","person","remove2",body));
        verify(store,never()).changeParticipation(any(),anyString(),any(),any());
    }
    @Test void practiceAssignRestoresSamePersonWithCurrentRegistrationAndVersionGuard() throws Exception {
        fixtures("ASSIGN");
        when(store.item(eq("item"),anyBoolean())).thenReturn(
                new Item("item","org","SOCIAL_PRACTICE","Practice",10L,"ACTIVE",now));
        var prior=participant("REMOVED",null,null);
        var restored=new Participant("session","person","Person","ACTIVITY_REGISTRATION",21L,"ASSIGNED",null,null,3,null);
        when(activities.submittedUser(10L,21L)).thenReturn(8L);
        when(people.trustedBoundPerson(8L)).thenReturn("person");
        when(store.remainingCapacity("session")).thenReturn(1L);
        when(store.participant("session","person")).thenReturn(prior,restored);
        when(store.restoreParticipant(prior,"ACTIVITY_REGISTRATION",21L,7L)).thenReturn(1);
        var result=service.addParticipants(7L,"session","restore",json.readTree("{\"source\":\"ACTIVITY_REGISTRATIONS\",\"registrationIds\":[\"21\"]}"));
        assertEquals("ASSIGNED",result.path("items").get(0).path("state").asText());
        assertEquals("3",result.path("items").get(0).path("version").asText());
        verify(store).restoreParticipant(prior,"ACTIVITY_REGISTRATION",21L,7L);
        verify(store,never()).insertParticipant(any(),anyLong());
    }
}
