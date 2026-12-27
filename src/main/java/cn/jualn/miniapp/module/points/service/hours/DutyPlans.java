package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.api.ServiceAttendancePolicy;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper.*;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Item;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Session;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Participant;
import cn.jualn.miniapp.module.points.model.PointsPersonLabel;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigInteger;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.*;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsPage.page;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.*;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.*;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts.execute;
import static cn.jualn.miniapp.module.points.service.hours.DutyPlanRules.*;

/** Plan intent and bounded materialization. ServiceSession and ServiceParticipant own actual service facts. */
@Service
@RequiredArgsConstructor
@Transactional(isolation=Isolation.READ_COMMITTED)
public class DutyPlans {
    private final DutyPlanMapper plans;
    private final ServiceHoursMapper store;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    private static final Set<String> STATES=Set.of("DRAFT","ACTIVE","PAUSED","ENDED","DISCARDED");
    private static final ServiceHoursAuthorization.Duty[] READ={SERVICE_ITEM_MANAGE,SERVICE_ROSTER_MANAGE,
            SERVICE_HOURS_RECOGNIZE,SERVICE_RECORD_CORRECT,SERVICE_RECORD_IMPORT,POINTS_POLICY_MANAGE,DUTY_COORDINATE};

    private static final Set<String> HELPER_CHANGES=Set.of("SET_ATTENDANCE_PEOPLE","RESET_ATTENDANCE_PEOPLE");

    private void verifyHelpers(String organization,List<String> ids,LocalDateTime now) {
        if(ServiceAttendance.eligibleHelpers(people,organization,ids,now).size()!=ids.size())
            throw invalid("attendancePersonIds");
    }

    private Map<String,AttendanceFact> attendanceFacts(List<String> ids) {
        var facts=new HashMap<String,AttendanceFact>();
        if(!ids.isEmpty()) for(var fact:plans.attendanceFacts(ids)) facts.put(fact.sessionId(),fact);
        return facts;
    }

    private List<String> helperIds(AttendanceFact fact) {
        if(fact==null || fact.helpers()==null) return List.of();
        return Arrays.stream(json.convertValue(tree(fact.helpers()),String[].class)).sorted().toList();
    }

    void addAttendanceSettings(List<Map<String,Object>> items) {
        var ids=items.stream().filter(i->i.containsKey("recognitionStatus"))
                .map(i->(String)i.get("sessionId")).filter(Objects::nonNull).distinct().toList();
        if(ids.isEmpty()) return;
        var facts=attendanceFacts(ids);
        var all=facts.values().stream().flatMap(f->helperIds(f).stream()).distinct().toList();
        var names=people.personNames(all);
        for(var item:items) {
            var fact=facts.get(item.get("sessionId"));
            if(fact==null) continue;
            var helpers=helperIds(fact);
            item.put("attendancePersonIds",helpers);
            item.put("attendancePeople",labels(helpers,names));
            item.put("attendancePeopleOverridden",fact.overridden());
            item.put("attendanceMethod",fact.method());
            item.put("recognitionAvailableAt",format(ServiceAttendancePolicy.availableAt(fact.method(),fact.endTime())));
        }
    }

    private Plan plan(String id,boolean lock) {
        Plan p=plans.plan(id,lock);
        if(p==null) throw missing();
        return p;
    }
    private void write(Decision decision,String organization) {
        authorization.requireWrite(decision,organization,SERVICE_ITEM_MANAGE,DUTY_COORDINATE);
        authorization.requireWrite(decision,organization,SERVICE_ROSTER_MANAGE,DUTY_COORDINATE);
    }
    private void read(long actor,Plan p) { authorization.read(actor,READ).require(p.organization()); }
    private Item item(Plan p,boolean lock) {
        if(p.itemId()==null) return null;
        return ServiceSessionFacts.item(store,p.itemId(),lock);
    }
    String status(Plan p,Definition d,LocalDateTime now) {
        return Set.of("ACTIVE","PAUSED").contains(p.status())&&d.through().isBefore(shanghaiDate(now))?"ENDED":p.status();
    }
    JsonNode tree(String raw) {
        try { return json.readTree(raw); }
        catch (com.fasterxml.jackson.core.JsonProcessingException failure) { throw new IllegalStateException("Unreadable duty plan document",failure); }
    }
    private ObjectNode configuration(Plan p,Item i) {
        var c=(ObjectNode)tree(p.configuration());
        if(i!=null) c.set("credit",ServiceCreditChanges.current(store,json,i));
        return c;
    }
    private List<Map<String,Object>> labels(Collection<String> ids,Map<String,String> names) {
        return ids.stream().filter(names::containsKey).filter(x->names.get(x)!=null&&!names.get(x).isBlank())
                .map(x->wire("personId",x,"displayName",names.get(x))).toList();
    }
    private Map<String,Object> detail(long actor,Plan p,Item i,LocalDateTime now) {
        var c=configuration(p,i);
        var d=decode(c);
        var names=people.personNames(d.people());
        var hints=identityHints(actor,p.organization(),d.people(),now);
        var labels=labels(d.people(),names);
        labels.forEach(label->{var hint=hints.get(label.get("personId"));if(hint!=null) label.put("identityHint",hint);});
        var org=people.organizationFact(p.organization());
        if(org==null) throw missing();
        return wire("planId",p.id(),"organizationId",p.organization(),"organizationName",org.name(),
            "status",status(p,d,now),"version",Long.toString(p.version()),"configuration",c,"itemId",p.itemId(),
            "people",labels,"attendancePeople",labels(helpers(c),people.personNames(helpers(c))));
    }
    public Map<String,Object> get(long actor,String planId) {
        Plan p=plan(planId,false); read(actor,p);
        var result=detail(actor,p,item(p,false),store.now());
        var configuration=(JsonNode)result.get("configuration");
        result.put("creditRuleSummaries",ServiceCreditSummaries.read(store,json,p.organization(),"DUTY_SERVICE",configuration.path("credit")));
        return result;
    }
    public Map<String,Object> list(long actor,String organization,String requestedStatus,String keyword,int limit,String cursor) {
        if(requestedStatus!=null&&!STATES.contains(requestedStatus)) throw invalid("status");
        if(keyword!=null&&keyword.length()>100) throw invalid("keyword");
        var scope=authorization.read(actor,READ);
        var orgs=scope.filter(organization);
        var pg=page("duty-plans",actor,limit,cursor,organization,requestedStatus,keyword,
            orgs==null?"ALL":new TreeSet<>(orgs));
        var now=store.now();
        var rows=plans.plans(orgs,keyword,requestedStatus,shanghaiDate(now),pg.offset(),pg.fetch());
        var facts=people.organizationFacts(rows.stream().map(Plan::organization).distinct().toList());
        return pg.result(rows.stream().map(p->{
            var c=tree(p.configuration());var d=decode(c);var org=facts.get(p.organization());
            if(org==null) throw missing();
            return wire("planId",p.id(),"organizationId",p.organization(),"organizationName",org.name(),
                "status",status(p,d,now),"version",Long.toString(p.version()),"itemId",p.itemId(),
                "title",d.title(),"location",d.location(),"period",c.get("period"),"rotation",d.rotation());
        }).toList());
    }
    public Object options(long actor,String organization,String keyword,int limit,String cursor) {
        if(keyword!=null&&keyword.length()>100) throw invalid("keyword");
        var decision=authorization.decision(actor);
        authorization.scope(decision,SERVICE_ITEM_MANAGE,DUTY_COORDINATE).require(organization);
        authorization.scope(decision,SERVICE_ROSTER_MANAGE,DUTY_COORDINATE).require(organization);
        people.lock(false);
        var p=page("duty-people",actor,limit,cursor,organization,keyword);
        var rows=people.registeredMemberOptions(organization,people.now(),keyword,p.offset(),p.fetch());
        return p.fromWindow(rows.stream().map(r->{
            var label=new PointsPersonLabel(r.personId(),r.displayName());
            return wire("personId",label.personId(),"displayName",label.displayName(),"identityHint",r.majorClass());
        }).toList());
    }
    private Map<String,String> identityHints(long actor,String organization,List<String> ids,LocalDateTime now) {
        if(ids.isEmpty()) return Map.of();
        var decision=authorization.decision(actor);
        if(decision==null) return Map.of();
        var scope=authorization.availableScope(decision,SERVICE_ROSTER_MANAGE,SERVICE_HOURS_RECOGNIZE,DUTY_COORDINATE);
        if(!scope.includes(organization)) return Map.of();
        return people.currentMemberIdentityHints(organization,ids,now==null?people.now():now);
    }

    private static final Set<String> RECOGNITION_STATUSES=Set.of("NOT_ENDED","PENDING","OVERDUE","COMPLETED");
    private static final Set<String> WORKLOAD_SORTS=Set.of("scheduledShiftCount","-scheduledShiftCount");

    private ServiceHoursAuthorization.Scope statisticsScope(long actor,Plan p) {
        var scope=authorization.read(actor,READ);
        scope.require(p.organization());
        return scope;
    }

    private void requireSamePlanVersion(Plan p) {
        if(!Objects.equals(plans.planVersion(p.id()),p.version())) throw stale();
    }

    private static String queryContext(String resource,long actor,Plan p,ServiceHoursAuthorization.Scope scope,
                                       StatisticsWindow window,String filter,String sort) {
        return QueryBoundCursor.fingerprint(Arrays.asList(resource,actor,p.id(),p.version(),p.organization(),
                scope.platform()?"ALL":new TreeSet<>(scope.organizations()),String.valueOf(window.from()),
                String.valueOf(window.through()),filter,sort));
    }

    private static void checkLimit(int limit) {
        if(limit<1||limit>100) throw invalid("limit");
    }

    private record OccurrencePosition(LocalDate date,LocalDateTime startsAt,String slotId) {
        static OccurrencePosition decode(String cursor,String context) {
            String position=QueryBoundCursor.decode(cursor,context);
            if(position==null) return null;
            try {
                String[] parts=position.split("\\|",-1);
                if(parts.length!=3||!parts[2].matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException();
                var date=LocalDate.parse(parts[0]);var starts=LocalDateTime.parse(parts[1]);
                if(date.getYear()<1000||date.getYear()>9999||starts.getYear()<999||starts.getYear()>9999)
                    throw new IllegalArgumentException();
                return new OccurrencePosition(date,starts,parts[2]);
            }catch(RuntimeException e){throw QueryBoundCursor.invalid();}
        }
        static String encode(OccurrenceRead row,String context) {
            return QueryBoundCursor.encode(row.date()+"|"+row.startsAt()+"|"+row.slotId(),context);
        }
    }

    private static int offset(String cursor,String context,int limit) {
        String position=QueryBoundCursor.decode(cursor,context);
        if(position==null) return 0;
        try {
            int result=Integer.parseInt(position);
            if(result<1||result>Integer.MAX_VALUE-limit-1) throw new IllegalArgumentException();
            return result;
        }catch(RuntimeException e){throw QueryBoundCursor.invalid();}
    }

    private static Map<String,Object> statisticsPage(List<Map<String,Object>> rows,String nextCursor) {
        var result=new LinkedHashMap<String,Object>();
        result.put("items",rows);
        result.put("nextCursor",nextCursor);
        return result;
    }

    public Map<String,Object> occurrences(long actor,String planId,String from,String through,int limit,String cursor) {
        return occurrences(actor,planId,from,through,null,limit,cursor);
    }

    public Map<String,Object> occurrences(long actor,String planId,String from,String through,String recognitionStatus,int limit,String cursor) {
        return occurrences(actor,planId,from,through,recognitionStatus,limit,cursor,store.now());
    }

    Map<String,Object> occurrences(long actor,String planId,String from,String through,String recognitionStatus,int limit,String cursor,LocalDateTime now) {
        Plan p=plan(planId,false);
        var scope=statisticsScope(actor,p);
        var window=statisticsWindow(from,through);
        checkLimit(limit);
        if(recognitionStatus!=null&&!RECOGNITION_STATUSES.contains(recognitionStatus)) throw invalid("recognitionStatus");
        String context=queryContext("duty-occurrences",actor,p,scope,window,recognitionStatus,null);
        var after=OccurrencePosition.decode(cursor,context);
        String state=status(p,decode(tree(p.configuration())),now);
        int workdays=p.itemId()==null?3:ServiceSchedule.recognitionWorkdays(store,json,p.itemId());
        var overdueThrough=ServiceSchedule.recognitionOverdueThrough(shanghaiDate(now),workdays);
        var rows=plans.occurrencePage(planId,p.itemId(),p.organization(),window.from(),window.through(),recognitionStatus,
                now,overdueThrough,after==null?null:after.date(),after==null?null:after.startsAt(),after==null?null:after.slotId(),limit+1);
        var included=rows.subList(0,Math.min(limit,rows.size()));
        String next=rows.size()>limit?OccurrencePosition.encode(included.get(included.size()-1),context):null;
        var result=included.stream().map(row->{
            var view=occurrenceView(row.occurrence(),state,now);
            if(row.recognitionStatus()!=null) {
                view.put("recognitionStatus",row.recognitionStatus());
                view.put("recognitionDueOn",ServiceSchedule.recognitionDueOn(row.date(),workdays).toString());
            }
            return view;
        }).toList();
        addAttendanceSettings(result);
        requireSamePlanVersion(p);
        return statisticsPage(result,next);
    }
    private record StatisticsWindow(LocalDate from, LocalDate through) {}

    private static StatisticsWindow statisticsWindow(String from,String through) {
        LocalDate first=date(from,"from"),last=date(through,"through");
        if(first==null&&last!=null) throw invalid("from");
        if(first!=null&&(last==null||last.isBefore(first)||ChronoUnit.DAYS.between(first,last)>=366))
            throw invalid("through");
        return new StatisticsWindow(first,last);
    }

    public Map<String,Object> workloads(long actor,String planId,String from,String through,int limit,String cursor) {
        return workloads(actor,planId,from,through,null,null,limit,cursor);
    }

    public Map<String,Object> workloads(long actor,String planId,String from,String through,String keyword,String sort,int limit,String cursor) {
        Plan p=plan(planId,false);
        var scope=statisticsScope(actor,p);
        var window=statisticsWindow(from,through);
        checkLimit(limit);
        if(keyword!=null&&(keyword.isEmpty()||keyword.length()>100)) throw invalid("keyword");
        if(sort!=null&&!WORKLOAD_SORTS.contains(sort)) throw invalid("sort");
        String context=queryContext("duty-plan-workloads",actor,p,scope,window,keyword,sort);
        int offset=offset(cursor,context,limit);
        List<Workload> rows=p.itemId()==null?List.of():plans.workloads(planId,p.itemId(),p.organization(),window.from(),
                window.through(),keyword,sort,offset,limit+1);
        var included=rows.subList(0,Math.min(limit,rows.size()));
        var hints=identityHints(actor,p.organization(),included.stream().map(Workload::personId).toList(),null);
        var result=included.stream().map(row->wire(
                "personId",row.personId(),"displayName",row.displayName(),"identityHint",hints.get(row.personId()),
                // Quantities are JSON integers; the global Long serializer is reserved for ID-safe strings.
                "scheduledShiftCount",BigInteger.valueOf(row.scheduledShiftCount()),
                "scheduledMinutes",BigInteger.valueOf(row.scheduledMinutes()),"assignedShiftCount",BigInteger.valueOf(row.assignedShiftCount()),
                "absentShiftCount",BigInteger.valueOf(row.absentShiftCount()),"effectiveShiftCount",BigInteger.valueOf(row.effectiveShiftCount()),
                "revokedShiftCount",BigInteger.valueOf(row.revokedShiftCount()),"recognizedMinutes",BigInteger.valueOf(row.recognizedMinutes()))).toList();
        requireSamePlanVersion(p);
        return statisticsPage(result,rows.size()>limit?QueryBoundCursor.encode(Integer.toString(offset+limit),context):null);
    }

    public Map<String,Object> recognitionSummary(long actor,String planId,String from,String through) {
        Plan p=plan(planId,false);read(actor,p);
        var window=statisticsWindow(from,through);
        // The plan has at most 800 current logical occurrences. One grouped query, not one read per session.
        List<RecognitionSession> rows=p.itemId()==null?List.of():
                plans.recognitionSessions(planId,p.itemId(),p.organization(),window.from(),window.through());
        long notEnded=0,pending=0,overdue=0,completed=0,assigned=0,absent=0,effective=0,revoked=0,minutes=0;
        if(!rows.isEmpty()) {
            var now=store.now();
            Integer workdays=null;
            for(var row:rows) {
                assigned+=row.assignedParticipantCount();
                absent+=row.absentParticipantCount();
                effective+=row.effectiveParticipantCount();
                revoked+=row.revokedParticipantCount();
                minutes+=row.recognizedMinutes();
                if(workdays==null&&!row.endsAt().isAfter(now)&&row.assignedParticipantCount()>0)
                    workdays=ServiceSchedule.recognitionWorkdays(store,json,p.itemId());
                LocalDate due=workdays==null?null:ServiceSchedule.recognitionDueOn(row.date(),workdays);
                switch(ServiceSchedule.recognitionStatus(row.endsAt(),row.assignedParticipantCount()>0,due,now)) {
                    case "NOT_ENDED" -> notEnded++;
                    case "PENDING" -> pending++;
                    case "OVERDUE" -> overdue++;
                    case "COMPLETED" -> completed++;
                    default -> throw new IllegalStateException("Unknown recognition status");
                }
            }
        }
        requireSamePlanVersion(p);
        return wire("scheduledSessionCount",rows.size(),"notEndedSessionCount",BigInteger.valueOf(notEnded),
                "pendingSessionCount",BigInteger.valueOf(pending),"overdueSessionCount",BigInteger.valueOf(overdue),"completedSessionCount",BigInteger.valueOf(completed),
                "assignedParticipantCount",BigInteger.valueOf(assigned),"absentParticipantCount",BigInteger.valueOf(absent),"effectiveParticipantCount",BigInteger.valueOf(effective),
                "revokedParticipantCount",BigInteger.valueOf(revoked),"recognizedMinutes",BigInteger.valueOf(minutes));
    }

    private String format(LocalDateTime utc) {return PlatformTime.formatBusinessIso(PlatformTime.fromUtc(utc));}
    private boolean editable(Occurrence o,String planStatus,LocalDateTime now) {
        return "ACTIVE".equals(planStatus)&&"SCHEDULED".equals(o.status())&&o.startsAt().isAfter(now)&&!o.occurred();
    }
    Map<String,Object> occurrenceView(Occurrence o,String planStatus,LocalDateTime now) {
        var members=tree(o.people());
        String adjustment=o.exception()==null?null:tree(o.exception()).path("type").asText();
        if(!"REPLACE_PEOPLE".equals(adjustment)&&!"CANCEL_OCCURRENCE".equals(adjustment)) adjustment=null;
        String skip=o.skipReason();
        if(skip==null&&"CANCEL_OCCURRENCE".equals(adjustment)&&"CANCELLED".equals(o.status())) skip="MANUAL_CANCEL";
        return wire("date",o.date().toString(),"slotId",o.slotId(),"startsAt",format(o.startsAt()),"endsAt",format(o.endsAt()),
            "location",o.location(),"groupName",o.groupName(),"sessionId",o.sessionId(),"status",o.status(),
            "editable",editable(o,planStatus,now),"adjustmentType",adjustment,"skipReason",skip,"participantCount","SCHEDULED".equals(o.status())?members.size():0,
            "peoplePreview", "SCHEDULED".equals(o.status())?java.util.stream.StreamSupport.stream(members.spliterator(),false).limit(5).toList():List.of());
    }
    private List<String> memberIds(Occurrence o) {
        return java.util.stream.StreamSupport.stream(tree(o.people()).spliterator(),false).map(x->x.path("personId").asText()).toList();
    }
    private Set<String> ineligible(String org,Collection<String> ids,LocalDateTime now) {
        var all=List.copyOf(ids);var missing=new LinkedHashSet<String>();
        for(int i=0;i<all.size();i+=100) {
            var window=all.subList(i,Math.min(i+100,all.size()));
            var verified=people.verifiedCurrentMembers(org,window,now);
            for(var person:window) if(!verified.contains(person)) missing.add(person);
        }
        return missing;
    }
    private boolean eligible(String org,Collection<String> ids,LocalDateTime now) {
        return ineligible(org,ids,now).isEmpty();
    }
    private void checkCredit(Plan p,Item existing,JsonNode credit,Definition d) {
        if(credit==null) throw invalid("credit");
        var test=existing!=null?existing:new Item(p.id(),p.organization(),"DUTY_SERVICE",d.title(),null,"ACTIVE",p.createdAt());
        var bindings=ServiceCreditChanges.selection(store,json,test,credit,existing==null);
        for(var binding:bindings) {
            var rule=store.creditRule(binding.revisionId());
            if(rule==null||rule.effectiveFrom().isAfter(d.from())) throw invalid("configuration/credit");
        }
    }
    public JsonNode create(long actor,String key,JsonNode body) {
        fields(body,"organizationId","configuration");
        String org=id(body,"organizationId");var decision=authorization.begin(actor);write(decision,org);people.lock(false);
        return execute(store,json,actor,"ADMIN","create-duty-plan","",key,body,()->{
            var d=decode(body.path("configuration"));var c=(ObjectNode)body.path("configuration").deepCopy();
            if(!c.has("credit")) c.putObject("credit").put("enabled",false);
            var now=store.now();
            var p=new Plan(id(),org,null,"DRAFT",1,c.toString(),now);
            people.requireOrganization(org);
            if(overlap(d)) throw state("值班时段重叠");
            var expansion=expand(d); if(expansion.size()>800||expansion.stream().mapToInt(x->x.people().size()).sum()>10000) throw state("值班计划超过可安排规模");
            if(!eligible(org,d.people(),now)) throw state("部分人员不再符合组织安排条件");
            if(!helpers(c).isEmpty()) authorization.requireWrite(decision,org,DUTY_COORDINATE);
            verifyHelpers(org,helpers(c),now);
            checkCredit(p,null,c.get("credit"),d);
            plans.insertPlan(p,actor);
            plans.insertChangeHistory(new ChangeHistory(id(),p.id(),actor,now,null,p.version(),"CREATE",
                    json.valueToTree(wire("added",0,"changed",0,"cancelled",0,"retained",0)).toString()));
            return detail(actor,p,null,now);
        },false);
    }

    private record Result(ObjectNode config,Definition definition,String status,List<Occurrence> current,
            List<Occurrence> next,List<Occurrence> dirty,List<Map<String,Object>> blockers,
            int added,int changed,int cancelled,int retained,String digest,List<Map<String,Object>> sample,Map<String,Object> conflicts,
            Map<String,Object> activationSummary) {}

    private static Key key(Occurrence o) {return new Key(o.date(),o.slotId());}
    private Occurrence copied(Occurrence o,String status,String exception,String session) {
        return copied(o,status,exception,session,"SCHEDULED".equals(status)?null:o.skipReason());
    }
    private Occurrence copied(Occurrence o,String status,String exception,String session,String skipReason) {
        return new Occurrence(o.planId(),o.date(),o.slotId(),o.startsAt(),o.endsAt(),o.location(),o.groupName(),o.people(),
            status,exception,session,o.occurred(),skipReason);
    }
    private Occurrence projected(String planId,Planned row,String status,String exception,Map<String,String> names,String session) {
        var ids=row.people();
        if(exception!=null) {
            var ex=tree(exception);
            if("REPLACE_PEOPLE".equals(ex.path("type").asText())) ids=ids(ex,"personIds");
            if("CANCEL_OCCURRENCE".equals(ex.path("type").asText())) status="CANCELLED";
        }
        return new Occurrence(planId,row.key().date(),row.key().slotId(),row.starts(),row.ends(),row.location(),
            row.groupName(),json.valueToTree(labels(ids,names)).toString(),status,exception,session,false);
    }
    private boolean same(Occurrence a,Occurrence b) {
        return a.startsAt().equals(b.startsAt())&&a.endsAt().equals(b.endsAt())&&a.location().equals(b.location())
            &&Objects.equals(a.groupName(),b.groupName())&&new HashSet<>(memberIds(a)).equals(new HashSet<>(memberIds(b)))
            &&a.status().equals(b.status())&&Objects.equals(a.skipReason(),b.skipReason())
            &&Objects.equals(a.exception()==null?null:tree(a.exception()),b.exception()==null?null:tree(b.exception()));
    }
    /** ACTIVATE evaluates planned identities before display-name projection; a missing name does not
     * turn a configured participant with a future slot into an unassigned participant. */
    private Map<String,Object> activationSummary(Definition definition,List<Planned> expanded,
                                                Collection<Occurrence> next,List<Occurrence> scheduled,LocalDateTime now) {
        // Expansion returns an extra sentinel row when the calendar exceeds the hard limit.
        // Its cut-off is not evidence of the complete intended schedule.
        if(expanded.size()>800) return null;
        var byKey=new HashMap<Key,Planned>();
        expanded.forEach(row->byKey.put(row.key(),row));
        var configured=new HashSet<>(definition.people());
        var assigned=new HashSet<String>();
        Map<String,Object> first=null;
        for(var row:scheduled) {
            if(!row.startsAt().isAfter(now)) continue;
            var planned=byKey.get(key(row));
            var ids=planned==null?memberIds(row):planned.people();
            if(planned!=null&&row.exception()!=null) {
                var exception=tree(row.exception());
                if("REPLACE_PEOPLE".equals(exception.path("type").asText())) ids=ids(exception,"personIds");
            }
            var participants=new LinkedHashSet<>(ids);
            for(var id:participants) if(configured.contains(id)) assigned.add(id);
            if(first==null) first=wire("date",row.date().toString(),"startsAt",format(row.startsAt()),
                    "endsAt",format(row.endsAt()),"location",row.location(),"groupName",row.groupName(),
                    "participantCount",participants.size(),"personIds",List.copyOf(participants));
        }
        int skipped=0;
        for(var row:next) if("SKIPPED".equals(row.status())&&"BEFORE_ACTIVATION".equals(row.skipReason())) skipped++;
        return wire("scheduledPeopleCount",assigned.size(),"unassignedPeopleCount",configured.size()-assigned.size(),
                "skippedBeforeActivationCount",skipped,"firstScheduledOccurrence",first);
    }
    private void block(List<Map<String,Object>> blockers,String code,String message,Object... details) {
        if(blockers.stream().noneMatch(x->code.equals(x.get("code")))) {
            var blocker=wire("code",code,"message",message);blocker.putAll(wire(details));blockers.add(blocker);
        }
    }
    private void capacity(List<Map<String,Object>> blockers,int shifts,int personShifts) {
        if(shifts>800) block(blockers,"CAPACITY_EXCEEDED","计划超过800个班次","actualCount",shifts,"limit",800);
        else if(personShifts>10000) block(blockers,"CAPACITY_EXCEEDED","计划超过10000人班次","actualCount",personShifts,"limit",10000);
    }
    private Result evaluate(Decision decision,Plan p,Item i,JsonNode change,LocalDateTime now) {
        var c=configuration(p,i);var d=decode(c);var oldStatus=status(p,d,now);
        String type=choice(change,"type",Set.of("EDIT","ACTIVATE","PAUSE","RESUME","END","CANCEL_OCCURRENCE","REPLACE_PEOPLE","SET_ATTENDANCE_PEOPLE","RESET_ATTENDANCE_PEOPLE","DISCARD"));
        // Discard is a terminal draft decision, not a schedule change. It must remain
        // possible even if proposed people or credit rules are no longer eligible.
        if ("DISCARD".equals(type)) {
            fields(change,"type");
            if(!"DRAFT".equals(oldStatus)||p.itemId()!=null) throw state("仅草稿可以作废");
            var fingerprint=hash(canonical(json.valueToTree(wire("version",p.version(),"status",oldStatus,
                    "configuration",c,"change",change))).toString());
            return new Result(c,d,"DISCARDED",List.of(),List.of(),List.of(),List.of(),0,0,0,0,
                    fingerprint,List.of(),null,null);
        }
        if("DISCARDED".equals(oldStatus)) throw state("计划已作废");
        if("ENDED".equals(oldStatus)) throw state("计划已结束");
        boolean helperChange=HELPER_CHANGES.contains(type);
        boolean defaultsChanged=false;
        String nextStatus=oldStatus;
        switch(type) {
            case "EDIT" -> {
                fields(change,"type","configuration");
                var replacement=change.path("configuration");
                var newDefinition=decode(replacement);
                defaultsChanged=!new HashSet<>(helpers(c)).equals(new HashSet<>(helpers(replacement)));
                if(defaultsChanged) {
                    authorization.requireWrite(decision,p.organization(),DUTY_COORDINATE);
                    verifyHelpers(p.organization(),helpers(replacement),now);
                }
                if(i!=null) {
                    for(String fixed:List.of("title","period","attendanceRule","attendanceMethod")) if(!c.get(fixed).equals(replacement.get(fixed))) throw invalid("configuration/"+fixed);
                    if(replacement.has("credit")&&!canonical(c.get("credit")).equals(canonical(replacement.get("credit"))))
                        throw invalid("configuration/credit");
                }
                ObjectNode updated=(ObjectNode)replacement.deepCopy();
                if(i!=null) updated.set("credit",c.get("credit"));
                else if(!updated.has("credit")) updated.putObject("credit").put("enabled",false);
                c=updated;d=newDefinition;
            }
            case "ACTIVATE" -> {fields(change,"type"); if(!"DRAFT".equals(oldStatus)) throw state("仅草稿可以启用");nextStatus="ACTIVE";}
            case "PAUSE" -> {fields(change,"type"); if(!"ACTIVE".equals(oldStatus)) throw state("仅启用计划可以暂停");nextStatus="PAUSED";}
            case "RESUME" -> {fields(change,"type"); if(!"PAUSED".equals(oldStatus)) throw state("仅暂停计划可以恢复");nextStatus="ACTIVE";}
            case "END" -> {fields(change,"type"); if(!Set.of("ACTIVE","PAUSED").contains(oldStatus)) throw state("该计划无法结束");nextStatus="ENDED";}
            case "SET_ATTENDANCE_PEOPLE","RESET_ATTENDANCE_PEOPLE" -> {
                authorization.requireWrite(decision,p.organization(),DUTY_COORDINATE);
                if(!"ACTIVE".equals(oldStatus)||!ServiceAttendancePolicy.qr(c.path("attendanceMethod").asText()))
                    throw state("仅启用的扫码班次可以设置签到人");
                if("SET_ATTENDANCE_PEOPLE".equals(type)) {
                    fields(change,"type","date","slotId","attendancePersonIds");
                    verifyHelpers(p.organization(),helpers(change),now);
                } else {
                    fields(change,"type","date","slotId");
                    verifyHelpers(p.organization(),helpers(c),now);
                }
            }
            case "CANCEL_OCCURRENCE","REPLACE_PEOPLE" -> {
                if(!"ACTIVE".equals(oldStatus)) throw state("仅启用计划可调整单次安排");
                if("REPLACE_PEOPLE".equals(type)) {fields(change,"type","date","slotId","personIds");ids(change,"personIds");}
                else fields(change,"type","date","slotId");
            }
            default -> throw invalid("type");
        }
        if(Set.of("ACTIVATE","RESUME").contains(type)) verifyHelpers(p.organization(),helpers(c),now);
        var blockers=new ArrayList<Map<String,Object>>();
        if(overlap(d)) block(blockers,"SCHEDULE_CONFLICT","同一值班计划的时段不能重叠");
        var expanded=expand(d);
        if(expanded.size()>800) block(blockers,"CAPACITY_EXCEEDED","计划超过800个班次","limit",800);
        else capacity(blockers,expanded.size(),expanded.stream().mapToInt(x->x.people().size()).sum());
        var current=plans.occurrences(p.id(),null,null,null,null);
        var existing=new LinkedHashMap<Key,Occurrence>();
        current.forEach(o->existing.put(key(o),o));
        var next=new LinkedHashMap<Key,Occurrence>(existing);
        var desired=new LinkedHashSet<String>();
        if (!helperChange && !Set.of("REPLACE_PEOPLE","CANCEL_OCCURRENCE","PAUSE","END").contains(type)) {
            for(var row:expanded) {
                var old=existing.get(row.key());
                if(!row.starts().isAfter(now)||(old!=null&&!old.startsAt().isAfter(now))) continue;
                var exception=old==null||old.exception()==null?null:tree(old.exception());
                if(exception!=null&&"CANCEL_OCCURRENCE".equals(exception.path("type").asText())) continue;
                desired.addAll(exception!=null&&"REPLACE_PEOPLE".equals(exception.path("type").asText())?ids(exception,"personIds"):row.people());
            }
            if("DRAFT".equals(oldStatus)&&"EDIT".equals(type)) desired.addAll(d.people());
        }
        Key single=null;
        if(helperChange||type.equals("CANCEL_OCCURRENCE")||type.equals("REPLACE_PEOPLE")) {
            single=new Key(date(text(change,"date",10),"date"),localKey(change,"slotId"));
            var target=existing.get(single);
            if(target==null||!editable(target,oldStatus,now)) block(blockers,"LOCKED_OCCURRENCE","该班次已开始、取消或有出席记录",
                    "date",single.date().toString(),"slotId",single.slotId());
            if(type.equals("REPLACE_PEOPLE")) desired.addAll(ids(change,"personIds"));
        }
        boolean needsPeople=!Set.of("PAUSE","END","CANCEL_OCCURRENCE").contains(type);
        var invalidPeople=needsPeople?ineligible(p.organization(),desired,now):Set.<String>of();
        var names=people.personNames(List.copyOf(desired));
        if(needsPeople) {
            var groupByPerson=new HashMap<String,String>();
            for(var group:d.groups()) for(var person:group.people()) groupByPerson.put(person,group.id());
            var affected=new ArrayList<Map<String,Object>>();
            for(var person:desired) {
                String reason=invalidPeople.contains(person)?"NOT_CURRENT_MEMBER":
                        (names.get(person)==null||names.get(person).isBlank()?"NAME_UNAVAILABLE":null);
                if(reason!=null) affected.add(wire("personId",person,"groupId",groupByPerson.get(person),"reasonCode",reason));
            }
            if(!affected.isEmpty()) block(blockers,"PERSON_INELIGIBLE","部分人员需要重新核实安排资格或资料",
                    "affectedCount",affected.size(),"affectedPeople",affected.subList(0,Math.min(100,affected.size())));
        }
        if(i==null&&needsPeople) checkCredit(p,null,c.get("credit"),d);
        if(type.equals("ACTIVATE")&&expanded.stream().noneMatch(o->o.starts().isAfter(now))) block(blockers,"NO_FUTURE_OCCURRENCE","没有尚未开始的值班班次");
        if(single!=null) {
            var old=existing.get(single);
            if(!helperChange&&old!=null&&editable(old,oldStatus,now)) {
                String ex=canonical(change).toString();
                if(type.equals("CANCEL_OCCURRENCE")) next.put(single,copied(old,"CANCELLED",ex,old.sessionId(),"MANUAL_CANCEL"));
                else {
                    var candidate=new Occurrence(p.id(),old.date(),old.slotId(),old.startsAt(),old.endsAt(),old.location(),old.groupName(),
                        json.valueToTree(labels(ids(change,"personIds"),names)).toString(),"SCHEDULED",ex,null,false);
                    next.put(single,same(old,candidate)?old:new HashSet<>(memberIds(old)).equals(new HashSet<>(memberIds(candidate)))?copied(candidate,candidate.status(),ex,old.sessionId()):candidate);
                }
            }
        } else if(type.equals("PAUSE")||type.equals("END")) {
            for(var old:current) {
                if(!old.startsAt().isAfter(now)||!"SCHEDULED".equals(old.status())) continue;
                if(old.occurred()) {block(blockers,"LOCKED_OCCURRENCE","计划含有已发生的班次，不能撤销","date",old.date().toString(),"slotId",old.slotId());continue;}
                next.put(key(old),copied(old,type.equals("PAUSE")?"SKIPPED":"CANCELLED",old.exception(),old.sessionId(),
                        type.equals("PAUSE")?"PLAN_PAUSED":"PLAN_ENDED"));
            }
        } else {
            var recurrence=new LinkedHashSet<Key>();
            for(var row:expanded) {
                recurrence.add(row.key());
                var old=existing.get(row.key());
                // Past or started facts are immutable. Never create retrospective schedules on edit.
                if(old!=null&&!old.startsAt().isAfter(now)) continue;
                if(old==null&&!row.starts().isAfter(now)&&!type.equals("ACTIVATE")&&!oldStatus.equals("DRAFT")) continue;
                if(old!=null&&old.startsAt().isAfter(now)&&!row.starts().isAfter(now)) {block(blockers,"LOCKED_OCCURRENCE","不能把未来班次调整到已经开始的时段","date",old.date().toString(),"slotId",old.slotId());continue;}
                String rowStatus=row.starts().isAfter(now)&&"ACTIVE".equals(nextStatus)?"SCHEDULED":"SKIPPED";
                if(oldStatus.equals("DRAFT")&&type.equals("EDIT")&&row.starts().isAfter(now)) rowStatus="SCHEDULED";
                String exception=old==null?null:old.exception();
                var candidate=projected(p.id(),row,rowStatus,exception,names,null);
                if(!"SCHEDULED".equals(candidate.status())) {
                    String cause=old!=null&&old.status().equals(candidate.status())?old.skipReason():
                            ("CANCELLED".equals(candidate.status())?"MANUAL_CANCEL":
                            (!row.starts().isAfter(now)&&"ACTIVATE".equals(type)?"BEFORE_ACTIVATION":
                            ("PAUSED".equals(nextStatus)?"PLAN_PAUSED":null)));
                    candidate=copied(candidate,candidate.status(),exception,null,cause);
                }
                if(old!=null&&same(old,candidate)) {next.put(row.key(),old);continue;}
                if(old!=null&&old.occurred()) {block(blockers,"LOCKED_OCCURRENCE","已有出席记录的班次不可调整","date",old.date().toString(),"slotId",old.slotId());continue;}
                // A cancelled/skipped occurrence keeps its last physical association unless a replacement is materialized.
                if(old!=null&&!"SCHEDULED".equals(candidate.status())
                    &&old.startsAt().equals(candidate.startsAt())&&old.endsAt().equals(candidate.endsAt())
                    &&old.location().equals(candidate.location())&&new HashSet<>(memberIds(old)).equals(new HashSet<>(memberIds(candidate))))
                    candidate=copied(candidate,candidate.status(),exception,old.sessionId());
                next.put(row.key(),candidate);
            }
            for(var old:current) if(!recurrence.contains(key(old))&&old.startsAt().isAfter(now)&&"SCHEDULED".equals(old.status())) {
                if(old.occurred()) block(blockers,"LOCKED_OCCURRENCE","已有出席记录的班次不可调整","date",old.date().toString(),"slotId",old.slotId());
                else next.put(key(old),copied(old,"CANCELLED",old.exception(),old.sessionId(),"PLAN_CHANGED"));
            }
        }
        var previous=defaultsChanged?attendanceFacts(current.stream().map(Occurrence::sessionId)
                .filter(Objects::nonNull).toList()):Map.<String,AttendanceFact>of();
        int added=0,changed=0,cancelled=0,retained=0;
        var dirty=new ArrayList<Occurrence>();
        for(var entry:next.entrySet()) {
            var old=existing.get(entry.getKey()); var row=entry.getValue();
            if(old!=null&&old.equals(row)) {
                var fact=old.sessionId()==null?null:previous.get(old.sessionId());
                boolean settings=helperChange && entry.getKey().equals(single) || fact!=null && !fact.overridden();
                if(!settings || !editable(old,oldStatus,now)) {retained++;continue;}
            }
            dirty.add(row);
            if(old==null) {if("SCHEDULED".equals(row.status())) added++;else retained++;}
            else if("SCHEDULED".equals(old.status())&&!"SCHEDULED".equals(row.status())) cancelled++;
            else if(!"SCHEDULED".equals(old.status())&&"SCHEDULED".equals(row.status())) added++;
            else changed++;
        }
        capacity(blockers,next.size(),next.values().stream().filter(o->"SCHEDULED".equals(o.status())).mapToInt(o->memberIds(o).size()).sum());
        Comparator<Occurrence> order=Comparator.comparing(Occurrence::date).thenComparing(Occurrence::startsAt).thenComparing(Occurrence::slotId);
        dirty.sort(order);
        var scheduled=next.values().stream().filter(o->"SCHEDULED".equals(o.status())).sorted(order).toList();
        for(int idx=1;idx<scheduled.size();idx++) {
            var a=scheduled.get(idx-1);var b=scheduled.get(idx);
            if(a.date().equals(b.date())&&a.location().equals(b.location())&&b.startsAt().isBefore(a.endsAt())) block(blockers,"SCHEDULE_CONFLICT","班次与保留的实际安排重叠","date",b.date().toString(),"slotId",b.slotId());
        }
        final String state=nextStatus;
        var sample=dirty.stream().limit(20).map(o->occurrenceView(o,state,now)).toList();
        var conflictCheck=blockers.isEmpty()?previewConflicts(decision,dirty,existing):null;
        var fingerprint=hash(canonical(json.valueToTree(wire("version",p.version(),"status",oldStatus,"configuration",c,
            "change",change,"existing",current,"next",next.values(),"blockers",blockers,
            "conflictEvidence",conflictCheck==null?null:conflictCheck.evidence()))).toString());
        return new Result(c,d,nextStatus,current,List.copyOf(next.values()),dirty,blockers,added,changed,cancelled,retained,fingerprint,sample,
                conflictCheck==null?null:conflictCheck.response(),
                "ACTIVATE".equals(type)?activationSummary(d,expanded,next.values(),scheduled,now):null);
    }
    private record ConflictAssignment(String personId,LocalDate date,String slotId,LocalDateTime starts,LocalDateTime ends,
                                      String excludedSession) {}
    private record ConflictCheck(Map<String,Object> response,List<?> evidence) {}
    private static final java.time.format.DateTimeFormatter CLOCK=java.time.format.DateTimeFormatter.ofPattern("HH:mm");
    private static final java.time.format.DateTimeFormatter SQL_INSTANT=java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSSSS");

    /** Read-only advisory check: no preview record and no authorization grant for a subsequent write. */
    public Map<String,Object> checkConflicts(long actor,JsonNode body) {
        fields(body,"organizationId","planId","assignments");
        String organization=id(body,"organizationId");
        var decision=authorization.decision(actor);
        authorization.scope(decision,SERVICE_ITEM_MANAGE,DUTY_COORDINATE).require(organization);
        authorization.scope(decision,SERVICE_ROSTER_MANAGE,DUTY_COORDINATE).require(organization);
        people.lock(false);
        var now=store.now();
        String planId=body.has("planId")?id(body,"planId"):null;
        var existing=new HashMap<Key,Occurrence>();
        Plan p=null;String state=null;
        if(planId!=null) {
            p=plan(planId,false);
            if(!organization.equals(p.organization())) throw missing();
            state=status(p,decode(tree(p.configuration())),now);
            for(var row:plans.occurrences(planId,null,null,null,null)) existing.put(key(row),row);
        }
        var requested=body.path("assignments");
        if(!requested.isArray()||requested.isEmpty()||requested.size()>800) throw invalid("assignments");
        var assignments=new ArrayList<ConflictAssignment>();
        var keys=new HashSet<Key>();
        var pairs=new HashSet<ConflictAssignment>();
        LocalDate first=null,last=null;
        var persons=new LinkedHashSet<String>();
        for(var row:requested) {
            fields(row,"date","slotId","startsAt","endsAt","personIds");
            var day=date(text(row,"date",10),"date");
            var start=time(row,"startsAt");var end=time(row,"endsAt");
            if(!end.isAfter(start)) throw invalid("assignments/endsAt");
            String slot=row.has("slotId")?localKey(row,"slotId"):null;
            if(slot!=null&&!keys.add(new Key(day,slot))) throw invalid("assignments/slotId");
            var target=slot==null?null:existing.get(new Key(day,slot));
            // Only the caller's authorized, still editable exact occurrence may be excluded.
            String exclude=target!=null&&editable(target,state,now)?target.sessionId():null;
            first=first==null||day.isBefore(first)?day:first;
            last=last==null||day.isAfter(last)?day:last;
            var utcStart=PlatformTime.toUtc(day.atTime(start));
            var utcEnd=PlatformTime.toUtc(day.atTime(end));
            for(var person:ids(row,"personIds")) {
                persons.add(person);
                var pair=new ConflictAssignment(person,day,slot,utcStart,utcEnd,exclude);
                if(!pairs.add(pair)) throw invalid("assignments");
                assignments.add(pair);
                if(assignments.size()>10000) throw invalid("assignments");
            }
        }
        if(ChronoUnit.DAYS.between(first,last)>=366) throw invalid("assignments/date");
        if(!eligible(organization,persons,people.now())) throw invalid("assignments/personIds");
        var result=conflicts(decision,assignments,List.of());
        return result.response();
    }

    private ConflictCheck previewConflicts(Decision decision,List<Occurrence> dirty,Map<Key,Occurrence> before) {
        var assignments=new ArrayList<ConflictAssignment>();var excluded=new LinkedHashSet<String>();
        for(var row:dirty) {
            var old=before.get(key(row));
            if(old!=null&&"SCHEDULED".equals(old.status())&&old.sessionId()!=null) excluded.add(old.sessionId());
            if("SCHEDULED".equals(row.status())) for(var person:memberIds(row))
                assignments.add(new ConflictAssignment(person,row.date(),row.slotId(),row.startsAt(),row.endsAt(),null));
        }
        return assignments.isEmpty()?null:conflicts(decision,assignments,List.copyOf(excluded));
    }

    private ConflictCheck conflicts(Decision decision,List<ConflictAssignment> assignments,List<String> excluded) {
        var request=assignments.stream().map(pair->wire("personId",pair.personId(),"date",pair.date().toString(),
                "startsAt",SQL_INSTANT.format(pair.starts()),"endsAt",SQL_INSTANT.format(pair.ends()),"excludedSession",pair.excludedSession())).toList();
        var actual=plans.conflicts(json.valueToTree(request).toString(),json.valueToTree(excluded).toString());
        var byRequest=new HashMap<Integer,ConflictMatch>();
        for(var hit:actual) byRequest.put(hit.requestIndex()-1,hit);
        ServiceHoursAuthorization.Scope readable=actual.isEmpty()?null:authorization.availableScope(decision,READ);
        int count=0;var sample=new ArrayList<Map<String,Object>>();var evidence=new ArrayList<Map<String,Object>>();
        for(int k=0;k<assignments.size();k++) {
            var hit=byRequest.get(k);
            if(hit==null) continue;
            count++;
            var a=assignments.get(k);
            evidence.add(wire("index",k,"count",hit.matches(),"evidence",hit.fingerprint()));
            if(sample.size()>=100) continue;
            boolean disclose=hit!=null&&hit.matches()==1&&readable!=null&&readable.includes(hit.organizationId());
            sample.add(wire("personId",a.personId(),"date",a.date().toString(),"slotId",a.slotId(),
                    "startsAt",CLOCK.format(PlatformTime.fromUtc(a.starts())),"endsAt",CLOCK.format(PlatformTime.fromUtc(a.ends())),
                    "conflictType","SCHEDULE_OVERLAP","conflictingPlanId",disclose?hit.planId():null,
                    "conflictingPlanTitle",disclose?hit.planTitle():null,"conflictingLocation",disclose?hit.location():null));
        }
        return new ConflictCheck(wire("conflictCount",count,"conflicts",sample,"truncated",count>sample.size()),List.copyOf(evidence));
    }

    /** Keep the per-shift override through roster replacements without touching frozen grants. */
    private void synchronizeHelpers(Map<Key,Occurrence> old,List<Occurrence> changed,JsonNode config,JsonNode change) {
        if(!ServiceAttendancePolicy.qr(config.path("attendanceMethod").asText())) return;
        var rows=changed.stream().filter(o->"SCHEDULED".equals(o.status())).toList();
        if(rows.isEmpty()) return;
        var prior=attendanceFacts(rows.stream().map(o->old.get(key(o))).filter(Objects::nonNull)
                .map(Occurrence::sessionId).filter(Objects::nonNull).toList());
        var ids=rows.stream().map(Occurrence::sessionId).toList();
        var overrides=new ArrayList<String>();
        var assignments=new ArrayList<Helper>();
        var type=change.path("type").asText();
        for(var row:rows) {
            var before=old.get(key(row));
            var fact=before==null?null:prior.get(before.sessionId());
            boolean explicit="SET_ATTENDANCE_PEOPLE".equals(type);
            boolean inherit=!HELPER_CHANGES.contains(type)&&fact!=null&&fact.overridden();
            if(explicit||inherit) overrides.add(row.sessionId());
            var helpers=explicit?helpers(change):inherit?helperIds(fact):helpers(config);
            for(var person:helpers) assignments.add(new Helper(row.sessionId(),person));
        }
        plans.revokeCodes(ids);
        plans.removeHelpers(ids);
        plans.overrideHelpers(ids,false);
        if(!overrides.isEmpty()) plans.overrideHelpers(overrides,true);
        batches(assignments,500,plans::assignHelpers);
    }

    private void saveHistory(long actor,Plan previous,Plan updated,JsonNode change,Result result,LocalDateTime now) {
        String type=change.path("type").asText();
        boolean hasActual=updated.itemId()!=null;
        var summary=wire("added",hasActual?result.added():0,"changed",hasActual?result.changed():0,
                "cancelled",hasActual?result.cancelled():0,"retained",hasActual?result.retained():0);
        if(HELPER_CHANGES.contains(type)||Set.of("REPLACE_PEOPLE","CANCEL_OCCURRENCE").contains(type)) {
            var key=new Key(date(text(change,"date",10),"date"),localKey(change,"slotId"));
            summary.put("date",key.date().toString());summary.put("slotId",key.slotId());
            if("REPLACE_PEOPLE".equals(type)) {
                var old=result.current().stream().filter(o->key(o).equals(key)).findFirst().orElseThrow();
                var next=result.next().stream().filter(o->key(o).equals(key)).findFirst().orElseThrow();
                var priorMembers=new LinkedHashSet<>(memberIds(old));var currentMembers=new LinkedHashSet<>(memberIds(next));
                var added=new LinkedHashSet<>(currentMembers);added.removeAll(priorMembers);
                var removed=new LinkedHashSet<>(priorMembers);removed.removeAll(currentMembers);
                if(!added.isEmpty()) summary.put("addedPersonIds",List.copyOf(added));
                if(!removed.isEmpty()) summary.put("removedPersonIds",List.copyOf(removed));
            }
        }
        plans.insertChangeHistory(new ChangeHistory(id(),previous.id(),actor,now,previous.version(),updated.version(),
                type,json.valueToTree(summary).toString()));
    }

    public JsonNode preview(long actor,String planId,String key,JsonNode body) {
        fields(body,"expectedVersion","change");
        var decision=authorization.begin(actor);people.lock(false);var p=plan(planId,true);write(decision,p.organization());
        var i=item(p,true);
        return execute(store,json,actor,"ADMIN","preview-duty-plan",planId,key,body,()->{
            version(body,p.version());
            var now=store.now();var change=body.path("change");var result=evaluate(decision,p,i,change,now);
            var preview=new Preview(id(),planId,actor,p.version(),change.toString(),result.digest(),result.blockers().isEmpty(),now.plusMinutes(15));
            plans.insertPreview(preview);
            return wire("previewId",preview.id(),"expiresAt",wireTime(preview.expiresAt()),"expectedVersion",Long.toString(p.version()),
                "canApply",preview.canApply(),"added",result.added(),"changed",result.changed(),"cancelled",result.cancelled(),
                "retained",result.retained(),"blockers",result.blockers(),"sample",result.sample(),"conflicts",result.conflicts(),
                "activationSummary",result.activationSummary());
        },false);
    }
    private <T> void batches(List<T> rows,int size,java.util.function.Consumer<List<T>> consumer) {
        for(int start=0;start<rows.size();start+=size) consumer.accept(rows.subList(start,Math.min(start+size,rows.size())));
    }
    public JsonNode apply(long actor,String planId,String key,JsonNode body) {
        fields(body,"previewId"); String previewId=id(body,"previewId");
        var decision=authorization.begin(actor);people.lock(false);var p=plan(planId,true);write(decision,p.organization());
        var i=item(p,true);
        return execute(store,json,actor,"ADMIN","apply-duty-plan",planId,key,body,()->{
            var preview=plans.preview(previewId);
            if(preview==null||!planId.equals(preview.planId())||preview.actor()!=actor) throw missing();
            var now=store.now();
            if(!preview.canApply()||!now.isBefore(preview.expiresAt())) throw state("预览已失效，请重新核对计划");
            if(preview.expectedVersion()!=p.version()) throw stale();
            var result=evaluate(decision,p,i,tree(preview.change()),now);
            if(!result.blockers().isEmpty()||!result.digest().equals(preview.digest())) throw state("人员或安排已变化，请重新核对计划");
            String itemId=p.itemId();
            Item currentItem=i;
            if(itemId==null&&"ACTIVE".equals(result.status())) {
                itemId=id();
                currentItem=new Item(itemId,p.organization(),"DUTY_SERVICE",result.definition().title(),null,"ACTIVE",now);
                store.insertItem(currentItem,actor);
                store.setCredit(itemId,result.config().get("credit").toString());
            }
            if(itemId!=null) {
                var old=new HashMap<Key,Occurrence>();result.current().forEach(o->old.put(key(o),o));
                var cancel=new ArrayList<String>();var sessions=new ArrayList<Session>();
                var participants=new ArrayList<Participant>();var changed=new ArrayList<Occurrence>();var facts=new ArrayList<Occurrence>();
                for(var row:result.dirty()) {
                    var before=old.get(key(row));var actual=row;
                    if(before!=null&&"SCHEDULED".equals(before.status())&&before.sessionId()!=null
                        &&(!"SCHEDULED".equals(row.status())||!Objects.equals(before.sessionId(),row.sessionId()))) cancel.add(before.sessionId());
                    if("SCHEDULED".equals(row.status())&&row.sessionId()==null) {
                        var sessionId=id();var d=result.definition();actual=copied(row,row.status(),row.exception(),sessionId);

                        sessions.add(new Session(sessionId,itemId,d.title(),row.date(),row.date(),null,d.mode(),d.minutes(),
                            row.startsAt(),row.endsAt(),"ACTIVE",result.config().path("attendanceMethod").asText(),"DUTY_PLAN"));
                        for(var label:tree(row.people())) participants.add(new Participant(sessionId,label.path("personId").asText(),
                            label.path("displayName").asText(),"PERSON_SELECTION",null,"ASSIGNED",null,null,1,null));
                        facts.add(actual);
                    }
                    changed.add(actual);
                }
                // Item lock held across evaluation and these writes. Existing recognition also locks item first.
                batches(cancel,200,plans::cancelFutureSessions);
                batches(sessions,200,rows->plans.insertSessions(rows,actor));
                batches(participants,200,rows->plans.insertParticipants(rows,actor));
                batches(facts,200,plans::insertSessionFacts);
                batches(changed,200,plans::putOccurrences);
                if(!cancel.isEmpty()) plans.revokeCodes(cancel);
                synchronizeHelpers(old,changed,result.config(),tree(preview.change()));
            }
            var updated=new Plan(p.id(),p.organization(),itemId,result.status(),p.version()+1,result.config().toString(),p.createdAt());
            if(plans.updatePlan(updated,p.version())!=1) throw stale();
            saveHistory(actor,p,updated,tree(preview.change()),result,now);
            return detail(actor,updated,currentItem,now);
        },false);
    }
}
