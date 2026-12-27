package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper.Occurrence;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper.Plan;
import cn.jualn.miniapp.module.points.mapper.DutyPlanReadMapper;
import cn.jualn.miniapp.module.points.mapper.DutyPlanReadMapper.*;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Participant;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Session;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.*;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;

/** Read-only projections of current duty occurrences and append-only plan changes. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
public class DutyPlanReadQueries {
    private static final Duty[] PLAN_READ={SERVICE_ITEM_MANAGE,SERVICE_ROSTER_MANAGE,
            SERVICE_HOURS_RECOGNIZE,SERVICE_RECORD_CORRECT,SERVICE_RECORD_IMPORT,POINTS_POLICY_MANAGE,DUTY_COORDINATE};
    private static final Duty[] ROSTER_READ={SERVICE_ROSTER_MANAGE,SERVICE_HOURS_RECOGNIZE,DUTY_COORDINATE};
    // The exact independent record history permission; a roster grant alone is not a record-read grant.
    private static final Duty[] RECORD_READ={SERVICE_HOURS_RECOGNIZE,SERVICE_RECORD_CORRECT,SERVICE_RECORD_IMPORT,POINTS_HOURS_REPORT};
    private static final Set<String> STATES=Set.of("SCHEDULED","CANCELLED","SKIPPED");
    private static final Set<String> RECOGNITION=Set.of("NOT_ENDED","PENDING","OVERDUE","COMPLETED");
    private static final Set<String> PARTICIPATION=Set.of("ASSIGNED","ABSENT","EFFECTIVE","REVOKED");
    private static final Set<String> ISSUES=Set.of("MISSING_CHECK_IN","MISSING_CHECK_OUT","NO_EFFECTIVE_TIME");

    private final DutyPlanMapper plans;
    private final DutyPlanReadMapper reads;
    private final ServiceHoursMapper store;
    private final DutyPlans dutyPlans;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;

    private static void resource(String value,String field,boolean required) {
        if(value==null ? required : value.isBlank()||value.length()>128) throw invalid(field);
    }
    private static void choice(String value,String field,Set<String> choices) {
        if(value!=null&&!choices.contains(value)) throw invalid(field);
    }
    private static void limit(int limit) {
        if(limit<1||limit>100) throw invalid("limit");
    }
    private record Window(LocalDate from,LocalDate through) {}
    private static Window window(String from,String through,boolean required,int maximum) {
        var first=date(from,"from");
        var last=date(through,"through");
        if(first==null&&(last!=null||required)) throw invalid("from");
        if(first!=null&&(last==null||last.isBefore(first)||ChronoUnit.DAYS.between(first,last)>=maximum))
            throw invalid("through");
        return new Window(first,last);
    }
    private Plan plan(String id) {
        resource(id,"planId",true);
        var p=plans.plan(id,false);
        if(p==null) throw missing();
        return p;
    }
    private void sameVersion(Plan p) {
        if(!Objects.equals(plans.planVersion(p.id()),p.version())) throw stale();
    }
    private static Object scopeKey(ServiceHoursAuthorization.Scope scope) {
        return scope.platform()?"ALL":new TreeSet<>(scope.organizations());
    }
    private static Map<String,Object> page(List<Map<String,Object>> items,String nextCursor) {
        var result=new LinkedHashMap<String,Object>();
        result.put("items",items);
        result.put("nextCursor",nextCursor);
        return result;
    }
    private static <T> List<T> included(List<T> rows,int limit) {
        return rows.subList(0,Math.min(limit,rows.size()));
    }
    private static String time(LocalDateTime utc) {
        return PlatformTime.formatBusinessIso(PlatformTime.fromUtc(utc));
    }
    private static boolean localId(String value) {return value.matches("[A-Za-z0-9_-]{1,64}");}
    private record Position(LocalDate date,LocalDateTime startsAt,String planId,String slotId) {
        static Position decode(String cursor,String context,boolean cross) {
            var position=QueryBoundCursor.decode(cursor,context);
            if(position==null) return new Position(null,null,null,null);
            try {
                String[] parts=position.split("\\|",-1);
                if(parts.length!=(cross?4:3)||!localId(parts[parts.length-1])||(cross&&!localId(parts[2])))
                    throw new IllegalArgumentException();
                var day=LocalDate.parse(parts[0]);var start=LocalDateTime.parse(parts[1]);
                if(day.getYear()<1000||day.getYear()>9999||start.getYear()<999||start.getYear()>9999)
                    throw new IllegalArgumentException();
                return new Position(day,start,cross?parts[2]:null,parts[parts.length-1]);
            }catch(RuntimeException failure){throw QueryBoundCursor.invalid();}
        }
        static String encode(LocalDate date,LocalDateTime start,String planId,String slotId,String context) {
            return QueryBoundCursor.encode(date+"|"+start+"|"+(planId==null?"":planId+"|")+slotId,context);
        }
    }

    public Map<String,Object> personOccurrences(long actor,String planId,String personId,String from,String through,
            String participationState,String attendanceIssue,int limit,String cursor) {
        resource(personId,"personId",true);
        var p=plan(planId);
        var decision=authorization.decision(actor);
        var scope=authorization.scope(decision,PLAN_READ);
        scope.require(p.organization());
        var roster=authorization.scope(decision,ROSTER_READ);
        roster.require(p.organization());
        boolean records=authorization.availableScope(decision,RECORD_READ).includes(p.organization());
        var w=window(from,through,false,366);
        limit(limit);
        choice(participationState,"participationState",PARTICIPATION);
        choice(attendanceIssue,"attendanceIssue",ISSUES);
        var context=QueryBoundCursor.fingerprint(Arrays.asList("duty-person-occurrences",actor,p.id(),p.version(),
                p.organization(),scopeKey(scope),scopeKey(roster),records,personId,String.valueOf(w.from()),
                String.valueOf(w.through()),participationState,attendanceIssue));
        var after=Position.decode(cursor,context,false);
        var now=store.now();
        List<PersonOccurrence> rows=p.itemId()==null?List.of():reads.personOccurrences(planId,p.itemId(),
                p.organization(),personId,w.from(),w.through(),participationState,attendanceIssue,now,
                after.date(),after.startsAt(),after.slotId(),limit+1,records);
        var included=included(rows,limit);
        var result=included.stream().map(r->personView(r,personId,now,records)).toList();
        sameVersion(p);
        var last=rows.size()>limit?included.get(included.size()-1):null;
        return page(result,last==null?null:Position.encode(last.date(),last.startsAt(),null,last.slotId(),context));
    }

    private Map<String,Object> personView(PersonOccurrence r,String personId,LocalDateTime now,boolean records) {
        var session=new Session(r.sessionId(),r.itemId(),"",r.date(),r.date(),null,r.attendanceMode(),r.fixedMinutes(),
                r.startsAt(),r.endsAt(),"ACTIVE",r.attendanceMethod(),"DUTY_PLAN");
        var participant=new Participant(r.sessionId(),personId,r.name(),r.source(),r.registrationId(),
                r.participationState(),r.checkIn(),r.checkOut(),r.version(),r.recordId());
        var participation=wire("state",r.participationState(),"checkInAt",wireTime(r.checkIn()),
                "checkOutAt",wireTime(r.checkOut()),"candidateMinutes",ServiceHoursService.candidate(session,participant),
                "attendanceIssue",ServiceHoursService.attendanceIssue(session,participant,now),
                "recordId",records?r.recordId():null);
        String adjustment=r.exception()==null?null:dutyPlans.tree(r.exception()).path("type").asText(null);
        return wire("date",r.date().toString(),"slotId",r.slotId(),"sessionId",r.sessionId(),
                "startsAt",time(r.startsAt()),"endsAt",time(r.endsAt()),"location",r.location(),
                "groupName",r.groupName(),"adjustmentType","REPLACE_PEOPLE".equals(adjustment)?adjustment:null,
                "participation",participation,"recognizedMinutes",records&&"EFFECTIVE".equals(r.participationState())
                    &&"EFFECTIVE".equals(r.recordState())?r.recognizedMinutes():null);
    }

    /** No cross-plan frozen snapshot: every page uses current materialized occurrence facts. */
    public Map<String,Object> crossOccurrences(long actor,String organization,String planId,String from,String through,
            String personId,String recognitionStatus,String status,boolean includeAttendance,int limit,String cursor) {
        resource(organization,"organizationId",true);
        resource(planId,"planId",false);
        resource(personId,"personId",false);
        var decision=authorization.decision(actor);
        var scope=authorization.scope(decision,PLAN_READ);
        scope.require(organization);
        var roster=authorization.availableScope(decision,ROSTER_READ);
        if(personId!=null) { if(roster.isEmpty()) throw denied(); roster.require(organization); }
        boolean attendance=includeAttendance&&roster.includes(organization);
        var w=window(from,through,true,31);
        limit(limit);
        choice(recognitionStatus,"recognitionStatus",RECOGNITION);
        choice(status,"status",STATES);
        var context=QueryBoundCursor.fingerprint(Arrays.asList("duty-cross-occurrences",actor,organization,
                scopeKey(scope),scopeKey(roster),planId,from,through,personId,recognitionStatus,status,includeAttendance));
        var after=Position.decode(cursor,context,true);
        var now=store.now();
        var rows=reads.crossOccurrences(organization,planId,personId,w.from(),w.through(),status,recognitionStatus,
                now,shanghaiDate(now),after.date(),after.startsAt(),after.planId(),after.slotId(),limit+1);
        var included=included(rows,limit);
        if(rows.stream().anyMatch(row->row.recognitionStatus()!=null&&row.creditInvalid()))
            throw new IllegalStateException("Missing duty credit revision");
        if(included.isEmpty()) return page(List.of(),null);
        var org=people.organizationFact(organization);
        if(org==null) throw missing();
        var result=included.stream().map(r->{
            var o=new Occurrence(r.planId(),r.date(),r.slotId(),r.startsAt(),r.endsAt(),r.location(),r.groupName(),
                    r.people(),r.status(),r.exception(),r.sessionId(),r.occurred(),r.skipReason());
            var view=dutyPlans.occurrenceView(o,r.planStatus(),now);
            view.put("planId",r.planId());
            view.put("planTitle",r.planTitle());
            view.put("organizationId",organization);
            view.put("organizationName",org.name());
            if(r.recognitionStatus()!=null) {
                view.put("recognitionStatus",r.recognitionStatus());
                view.put("recognitionDueOn",ServiceSchedule.recognitionDueOn(r.date(),r.recognitionWorkdays()).toString());
            }
            return view;
        }).toList();
        dutyPlans.addAttendanceSettings(result);
        if(attendance) addAttendance(organization,result,now);
        var last=rows.size()>limit?included.get(included.size()-1):null;
        return page(result,last==null?null:Position.encode(last.date(),last.startsAt(),last.planId(),last.slotId(),context));
    }

    /** Preserve the proven plan-read protocol and add only requested, authorized current-session aggregates. */
    public Map<String,Object> planOccurrences(long actor,String planId,String from,String through,String recognitionStatus,
            int limit,String cursor) {
        var p=plan(planId);
        var decision=authorization.decision(actor);
        authorization.scope(decision,PLAN_READ).require(p.organization());
        boolean allowed=authorization.availableScope(decision,ROSTER_READ).includes(p.organization());
        var now=store.now();
        var result=dutyPlans.occurrences(actor,planId,from,through,recognitionStatus,limit,cursor,now);
        if(allowed) {
            @SuppressWarnings("unchecked")
            var items=(List<Map<String,Object>>)result.get("items");
            addAttendance(p.organization(),items,now);
        }
        sameVersion(p);
        return result;
    }

    private void addAttendance(String organization,List<Map<String,Object>> items,LocalDateTime now) {
        var ids=items.stream().filter(row->row.containsKey("recognitionStatus"))
                .map(row->(String) row.get("sessionId")).filter(Objects::nonNull).distinct().toList();
        if(ids.isEmpty()) return;
        ServiceAttendance.addSummaries(store,organization,items,ids,now);
    }

    private record HistoryPosition(LocalDateTime at,String id) {
        static HistoryPosition decode(String cursor,String context) {
            String value=QueryBoundCursor.decode(cursor,context);
            if(value==null) return new HistoryPosition(null,null);
            try {
                String[] parts=value.split("\\|",-1);
                if(parts.length!=2||!localId(parts[1])) throw new IllegalArgumentException();
                var at=LocalDateTime.parse(parts[0]);
                if(at.getYear()<999||at.getYear()>9999) throw new IllegalArgumentException();
                return new HistoryPosition(at,parts[1]);
            }catch(RuntimeException e){throw QueryBoundCursor.invalid();}
        }
    }
    public Map<String,Object> changes(long actor,String planId,int limit,String cursor) {
        var p=plan(planId);
        var scope=authorization.read(actor,PLAN_READ);
        scope.require(p.organization());
        limit(limit);
        // New rows are appended ahead of the cursor; never infer missing history from the plan's version.
        var context=QueryBoundCursor.fingerprint(List.of("duty-plan-changes",actor,p.id(),p.organization(),scopeKey(scope)));
        var after=HistoryPosition.decode(cursor,context);
        var rows=reads.changes(planId,after.at(),after.id(),limit+1);
        var included=included(rows,limit);
        var result=included.stream().map(this::historyView).toList();
        var last=rows.size()>limit?included.get(included.size()-1):null;
        return page(result,last==null?null:QueryBoundCursor.encode(last.changedAt()+"|"+last.id(),context));
    }

    private Map<String,Object> historyView(ChangeHistory row) {
        var summary=dutyPlans.tree(row.summary());
        return wire("changeId",row.id(),"type",row.changeType(),"changedAt",wireTime(row.changedAt()),
                "actorUserId",Long.toString(row.actorUserId()),"previousVersion",row.previousVersion()==null?null:row.previousVersion().toString(),
                "version",Long.toString(row.version()),"added",count(summary,"added"),"changed",count(summary,"changed"),
                "cancelled",count(summary,"cancelled"),"retained",count(summary,"retained"),"date",summary.get("date"),
                "slotId",summary.get("slotId"),"addedPersonIds",summary.get("addedPersonIds"),"removedPersonIds",summary.get("removedPersonIds"));
    }
    private static int count(JsonNode summary,String field) {
        var count=summary.path(field);
        if(!count.isIntegralNumber()||!count.canConvertToInt()||count.intValue()<0)
            throw new IllegalStateException("Incomplete duty plan change history");
        return count.intValue();
    }
}
