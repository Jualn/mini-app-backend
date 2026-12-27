package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess.RecognitionWindow;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VolunteerRecognitionPolicyTest {
    private final LocalDateTime now=LocalDateTime.of(2026,12,25,6,0);
    private final LocalDate today=LocalDate.of(2026,12,25);
    private Item item(Long activity) {return new Item("i","org","VOLUNTEERING","Volunteer",activity,"ACTIVE",now);}
    private Session session(LocalDate date,String mode,LocalDateTime ends) {
        return new Session("s","i","Shift",date,date,null,mode, "FIXED".equals(mode)?60:null,null,ends,"ACTIVE");
    }
    @Test void minuteDecisionRetainsOtherCategoryRules() {
        assertTrue(ServiceRecognition.canSetMinutes("VOLUNTEER_SCHEDULE","MANUAL",null));
        assertTrue(ServiceRecognition.canSetMinutes("VOLUNTEER_SCHEDULE","FIXED",60));
        assertTrue(ServiceRecognition.canSetMinutes("VOLUNTEER_SCHEDULE","CHECK_IN_OUT",60));
        assertTrue(ServiceRecognition.canSetMinutes("DUTY_PLAN","FIXED",60));
        assertTrue(ServiceRecognition.canSetMinutes("DUTY_PLAN","MANUAL",null));
        assertFalse(ServiceRecognition.canSetMinutes("DIRECT","FIXED",60));
        assertFalse(ServiceRecognition.canSetMinutes("DIRECT","CHECK_IN_OUT",60));
        assertTrue(ServiceRecognition.canSetMinutes("DIRECT","CHECK_IN_OUT",null));
    }
    @Test void volunteerDateWithoutEndWaitsForDayEndOrVerifiedActivityEnd() {
        var ongoing=new RecognitionWindow(true,true,false);
        var ended=new RecognitionWindow(true,true,true);
        assertFalse(ServiceSessionFacts.volunteerEnded(item(1L),session(today,"MANUAL",null),ongoing,now));
        assertTrue(ServiceSessionFacts.volunteerEnded(item(1L),session(today,"MANUAL",null),ended,now));
        assertFalse(ServiceSessionFacts.volunteerEnded(item(1L),session(today.plusDays(1),"FIXED",null),ended,now));
        assertTrue(ServiceSessionFacts.volunteerEnded(item(1L),session(today.minusDays(1),"FIXED",null),ongoing,now));
        assertFalse(ServiceSessionFacts.volunteerEnded(item(1L),session(today.minusDays(1),"FIXED",null),new RecognitionWindow(false,false,false),now));
        assertFalse(ServiceSessionFacts.volunteerEnded(item(1L),session(today.minusDays(1),"FIXED",null),new RecognitionWindow(true,false,false),now));
        assertFalse(ServiceSessionFacts.volunteerEnded(item(null),session(today,"MANUAL",null),null,now));
        assertTrue(ServiceSessionFacts.volunteerEnded(item(null),session(today.minusDays(1),"MANUAL",null),null,now));
    }
    @Test void volunteerCheckInOutUsesItsOwnActualEndNotWholeActivityEnd() {
        var ongoing=new RecognitionWindow(true,true,false);
        var ended=new RecognitionWindow(true,true,true);
        assertFalse(ServiceSessionFacts.volunteerEnded(item(1L),session(today,"CHECK_IN_OUT",now.plusMinutes(1)),ended,now));
        assertFalse(ServiceSessionFacts.volunteerEnded(item(1L),session(today,"CHECK_IN_OUT",now),ongoing,now));
        assertTrue(ServiceSessionFacts.volunteerEnded(item(1L),session(today,"CHECK_IN_OUT",now),ongoing,now.plusNanos(1000)));
        assertTrue(ServiceSessionFacts.volunteerEnded(item(null),session(today,"CHECK_IN_OUT",now),null,now.plusNanos(1000)));
    }
}
