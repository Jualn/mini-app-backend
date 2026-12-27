package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.api.ServiceAttendancePolicy;
import cn.jualn.miniapp.common.time.PlatformTime;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;

/** Deterministic, bounded recurrence expansion in Shanghai business time. */
final class DutyPlanRules {
    private DutyPlanRules() {}
    record Group(String id, String name, List<String> people) {}
    record Slot(String id, int weekday, LocalTime start, LocalTime end, String group) {}
    record Key(LocalDate date, String slotId) {}
    record Planned(Key key, LocalDateTime starts, LocalDateTime ends, String location,
                   String groupName, List<String> people) {}
    record Definition(String title, String location, LocalDate from, LocalDate through, String rotation,
                      List<Group> groups, List<Slot> slots, String mode, Integer minutes) {
        List<String> people() { return groups.stream().flatMap(g -> g.people.stream()).distinct().toList(); }
    }
    static String localKey(JsonNode node, String field) {
        String value = text(node, field, 64);
        if (!value.matches("[A-Za-z0-9_-]+")) throw invalid(field);
        return value;
    }
    static LocalTime time(JsonNode node,String field) {
        String value = text(node,field,5);
        if (!value.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) throw invalid(field);
        return LocalTime.parse(value);
    }
    static List<String> helpers(JsonNode input) {
        var ids=input.path("attendancePersonIds");
        if(!ids.isArray()) throw invalid("attendancePersonIds");
        return ids.isEmpty()?List.of():ids(input,"attendancePersonIds",ServiceAttendancePolicy.MAX_HELPERS);
    }
    static Definition decode(JsonNode body) {
        fields(body, "title","location","period","rotation","groups","slots","attendanceRule","credit","attendanceMethod","attendancePersonIds");
        var period=body.path("period");
        fields(period,"from","through");
        LocalDate from=date(text(period,"from",10),"period/from");
        LocalDate through=date(text(period,"through",10),"period/through");
        if (through.isBefore(from) || ChronoUnit.DAYS.between(from,through)>=366) throw invalid("period");
        String rotation=choice(body,"rotation",Set.of("FIXED","ROTATE"));
        var groups=new ArrayList<Group>();
        var groupIds=new HashSet<String>();
        var people=new HashSet<String>();
        for (var input:array(body,"groups")) {
            fields(input,"groupId","name","personIds");
            String key=localKey(input,"groupId");
            var members=ids(input,"personIds");
            if(!groupIds.add(key)) throw invalid("groups");
            for (String person:members) if(!people.add(person)) throw invalid("groups/personIds");
            if(people.size()>100) throw invalid("groups/personIds");
            groups.add(new Group(key,text(input,"name",100),members));
        }
        if("ROTATE".equals(rotation)&&groups.size()<2) throw invalid("groups");
        var slots=new ArrayList<Slot>();
        var slotIds=new HashSet<String>();
        for(var input:array(body,"slots")) {
            fields(input,"slotId","weekday","startsAt","endsAt","groupId");
            String key=localKey(input,"slotId");
            String group=localKey(input,"groupId");
            int weekday=positiveInt(input,"weekday");
            var start=time(input,"startsAt");
            var end=time(input,"endsAt");
            if(!slotIds.add(key)||!groupIds.contains(group)||weekday>7||!end.isAfter(start)) throw invalid("slots");
            slots.add(new Slot(key,weekday,start,end,group));
        }
        if(slots.size()>56) throw invalid("slots");
        var attendance=body.path("attendanceRule");
        String mode=choice(attendance,"mode",Set.of("FIXED","MANUAL","CHECK_IN_OUT"));
        Integer minutes=null;
        if("FIXED".equals(mode)) {
            fields(attendance,"mode","minutes");
            minutes=positiveInt(attendance,"minutes");
        } else fields(attendance,"mode");
        String method=choice(body,"attendanceMethod",ServiceAttendancePolicy.METHODS);
        if (!ServiceAttendancePolicy.compatible(mode,method)) throw invalid("attendanceMethod");
        if (!helpers(body).isEmpty() && !ServiceAttendancePolicy.qr(method)) throw invalid("attendancePersonIds");
        return new Definition(text(body,"title",200),text(body,"location",200),from,through,
            rotation,List.copyOf(groups),List.copyOf(slots),mode,minutes);
    }
    static boolean overlap(Definition d) {
        for(int i=0;i<d.slots.size();i++) for(int j=i+1;j<d.slots.size();j++) {
            var a=d.slots.get(i);var b=d.slots.get(j);
            if(a.weekday==b.weekday&&a.start.isBefore(b.end)&&b.start.isBefore(a.end)) return true;
        }
        return false;
    }
    static List<Planned> expand(Definition d) {
        LocalDate anchor=d.from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var byGroup=new HashMap<String,Integer>();
        for(int i=0;i<d.groups.size();i++) byGroup.put(d.groups.get(i).id,i);
        var result=new ArrayList<Planned>();
        for(LocalDate day=d.from;!day.isAfter(d.through);day=day.plusDays(1)) {
            long week=ChronoUnit.WEEKS.between(anchor,day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
            for(var slot:d.slots) {
                if(day.getDayOfWeek().getValue()!=slot.weekday) continue;
                int shift="ROTATE".equals(d.rotation)?(int)week:0;
                var group=d.groups.get((byGroup.get(slot.group)+shift)%d.groups.size());
                result.add(new Planned(new Key(day,slot.id),PlatformTime.toUtc(day.atTime(slot.start)),
                    PlatformTime.toUtc(day.atTime(slot.end)),d.location,group.name,group.people));
                // A single extra row is sufficient to prove an over-limit preview, never expand an unbounded calendar.
                if(result.size()>800) return result;
            }
        }
        result.sort(Comparator.comparing((Planned p)->p.key.date).thenComparing(Planned::starts)
            .thenComparing(p->p.key.slotId));
        return result;
    }
}
