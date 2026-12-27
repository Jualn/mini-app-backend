package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.notify.api.NotificationCreator;
import cn.jualn.miniapp.module.notify.model.NotificationChannel;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper.*;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.Placement;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.activity.service.participation.ActivityManagementDocument.*;

@Service
@RequiredArgsConstructor
public class VolunteerSchedules {
    private final ActivityMapper activities;
    private final ActivityParticipationMapper store;
    private final ActivityParticipationManagement management;
    private final ActivityServiceAttendanceAccess access;
    private final ActivityServiceParticipation service;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;
    private final NotificationCreator notifications;

    public record Helper(String personId,String displayName) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Session(String sessionId,String title,Integer capacity,int assignedCount,boolean locked,List<Helper> attendancePeople) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Row(String registrationId,String displayName,List<String> availableSessionIds,Integer maxSessions,
                      List<String> assignedSessionIds,List<String> draftSessionIds,List<String> conflictSessionIds,List<String> lockedSessionIds) {}
    public record Board(boolean recruitmentPaused,boolean published,boolean hasDraftChanges,boolean readOnly,
                        List<Session> sessions,List<Row> rows,cn.jualn.miniapp.module.activity.model.management.VolunteerProgress summary) {}
    public record Resource(Board board,String etag) {}
    private record Snapshot(Resource resource,Management owner,Scheduling status,List<Volunteer> volunteers,List<Slot> slots,
                            boolean auto) {}

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Resource read(long actor,long id) {
        var activity=activities.selectRegistrationActivity(id);
        if (activity==null) throw missing();
        return snapshot(actor,activity,false).resource();
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Resource replace(long actor,long id,String ifMatch,JsonNode body) {
        fields(body,"rows","publish","recruitmentPaused");
        if (!body.path("publish").isBoolean() || !body.path("recruitmentPaused").isBoolean()) throw invalid("publish");
        boolean publish=body.path("publish").booleanValue();
        boolean pause=body.path("recruitmentPaused").booleanValue();
        people.lock(false);
        var activity=activities.lockRegistrationActivity(id);
        if(activity==null) throw missing();
        var before=snapshot(actor,activity,true);
        StrongEtag.requireStrict(ifMatch,before.resource().etag(),"INVALID_VALUE");
        var board=before.resource().board();
        if(board.readOnly()) throw conflict("当前活动不可调整招募或安排");
        if(before.auto() && publish) throw invalid("publish");
        var requested=selection(body.path("rows"),board.rows().size());
        if (!publish && board.rows().stream().allMatch(row->row.draftSessionIds().equals(requested.get(row.registrationId())))) {
            if(store.saveSchedule(id,actor,before.status().revision(),pause,false)!=1) throw ContractProblemException.preconditionFailed();
            ManagedPersonService.recheckBeforeCommit(()->management.require(actor,id,"activity:edit"));
            return snapshot(actor,activity,false).resource();
        }
        var added=new ArrayList<Placement>();
        var removed=new ArrayList<Placement>();
        var drafts=new ArrayList<Draft>();
        var changed=new ArrayList<Long>();
        var counts=new HashMap<String,Integer>();
        var byId=before.slots().stream().collect(Collectors.toMap(Slot::sessionId,Function.identity()));
        var frozen=board.sessions().stream().filter(Session::locked).map(Session::sessionId).collect(Collectors.toSet());
        for(int index=0;index<board.rows().size();index++) {
            var row=board.rows().get(index);
            var volunteer=before.volunteers().get(index);
            var ids=requested.get(row.registrationId());
            if(ids==null) throw invalid("rows");
            validate(row,ids,byId,frozen);
            for(String slot:ids) counts.merge(slot,1,Integer::sum);
            if(!publish) drafts.add(new Draft(volunteer.id(),ids.equals(row.assignedSessionIds())?null:json.valueToTree(ids).toString()));
            else if(!ids.equals(row.assignedSessionIds())) {
                changed.add(volunteer.id());
                for(String slot:ids) if(!row.assignedSessionIds().contains(slot)) added.add(placement(slot,volunteer));
                for(String slot:row.assignedSessionIds()) if(!ids.contains(slot)) removed.add(placement(slot,volunteer));
            }
        }
        for(var slot:before.slots()) {
            if(slot.capacity()!=null && counts.getOrDefault(slot.sessionId(),0)>slot.capacity()) throw conflict("场次人数超过上限");
        }
        if(store.saveSchedule(id,actor,before.status().revision(),pause,publish)!=1) throw ContractProblemException.preconditionFailed();
        if(publish) {
            verifyNewParticipants(before,added);
            service.replacePlacements(before.owner().itemId(),actor,removed,added);
            store.markPublished(id,changed);
            notifyChanges(activity,before,changed);
        } else if(!drafts.isEmpty()) store.saveDrafts(id,drafts);
        ManagedPersonService.recheckBeforeCommit(()->management.require(actor,id,"activity:edit"));
        return snapshot(actor,activity,false).resource();
    }

    private void notifyChanges(Activity activity,Snapshot before,List<Long> changed) {
        if(changed.isEmpty()) return;
        var recipients=Set.copyOf(changed);
        for(var row:before.volunteers()) if(recipients.contains(row.id())) {
            notifications.create(NotifyPayload.builder()
                    .sourceKey("volunteer:"+activity.getId()+":"+(before.status().revision()+1)+":"+row.id())
                    .receiverId(row.userId()).type(NotifyType.SYSTEM)
                    .targetType(TargetType.ACTIVITY).targetId(activity.getId())
                    .title("志愿服务安排已更新").content("请查看本人的最新场次安排。")
                    .allowedChannels(Set.of(NotificationChannel.IN_APP)).build());
        }
    }

    private void verifyNewParticipants(Snapshot before,List<Placement> added) {
        if(added.isEmpty()) return;
        var incoming=added.stream().map(Placement::registrationId).collect(Collectors.toSet());
        var applicants=before.volunteers().stream().filter(v->incoming.contains(v.id())).toList();
        for(int start=0;start<applicants.size();start+=100){
            var group=applicants.subList(start,Math.min(start+100,applicants.size()));
            var current=people.trustedActivePersons(group.stream().map(Volunteer::userId).toList());
            var members=people.verifiedCurrentMembers(before.owner().organizationId(),group.stream().map(Volunteer::personId).toList(),people.now());
            for(var row:group) if(!row.personId().equals(current.get(row.userId())) || !members.contains(row.personId()))
                throw conflict("成员身份或报名关联已变更，请重新核实");
        }
    }

    private static Placement placement(String slot,Volunteer person) {
        return new Placement(slot,person.personId(),person.displayName(),person.id());
    }

    private static Map<String,List<String>> selection(JsonNode rows,int expected) {
        if(!rows.isArray() || rows.size()>500 || rows.size()!=expected) throw invalid("rows");
        var result=new HashMap<String,List<String>>();
        for(var row:rows) {
            fields(row,"registrationId","sessionIds");
            if(!row.path("sessionIds").isArray()) throw invalid("sessionIds");
            var selected=row.path("sessionIds").isEmpty()?List.<String>of():ids(row,"sessionIds",100).stream().sorted().toList();
            if(result.put(id(row,"registrationId"),selected)!=null) throw invalid("registrationId");
        }
        return result;
    }

    private static void validate(Row row,List<String> selected,Map<String,Slot> byId,Set<String> frozen) {
        if(!row.availableSessionIds().containsAll(selected) || row.maxSessions()!=null && selected.size()>row.maxSessions())
            throw conflict("安排超出成员可参与范围");
        if(!selected.containsAll(row.lockedSessionIds())) throw conflict("已有出席或认定事实");
        for(String id:frozen) if(selected.contains(id)!=row.assignedSessionIds().contains(id)) throw conflict("场次已锁定");
        var ordered=selected.stream().map(byId::get).sorted(Comparator.comparing(Slot::starts)).toList();
        LocalDateTime through=null;
        for(var slot:ordered) {
            if(through!=null && slot.starts().isBefore(through)) throw conflict("同一成员场次时间重叠");
            if(row.conflictSessionIds().contains(slot.sessionId()) && !row.assignedSessionIds().contains(slot.sessionId()))
                throw conflict("与成员其他正式安排时间冲突");
            through=slot.ends();
        }
    }

    private Snapshot snapshot(long actor,Activity activity,boolean writing) {
        long id=activity.getId();
        var owner=store.management(id);
        if(owner==null || owner.itemId()==null || owner.organizationId()==null) throw missing();
        var plan=parse(json,owner.participationPlan());
        if(plan==null || !"VOLUNTEERING".equals(plan.path("category").asText())) throw missing();
        management.require(actor,id,"activity:edit");
        var status=store.scheduling(id);
        boolean auto="AUTO_SINGLE".equals(plan.path("allocation").asText());
        List<Volunteer> volunteers=auto?List.of():store.volunteers(id);
        if(volunteers.size()>500 || volunteers.stream().anyMatch(v->v.personId()==null || v.available()==null)) throw conflict("报名数据待核实");
        var persons=volunteers.stream().map(Volunteer::personId).distinct().sorted().toList();
        if(writing) service.lockCalendars(persons);
        var now=store.utcNow();
        var window=access.recognitionWindow(id,now);
        boolean readOnly=activity.getDeletedAt()!=null || !Integer.valueOf(1).equals(activity.getPublishStatus())
                || !window.available() || window.ended();
        var slots=store.slots(id);
        var definitions=management.definitions(id,plan);
        var allHelpers=definitions.values().stream().flatMap(n->strings(n.path("attendancePersonIds")).stream()).distinct().toList();
        var names=people.personNames(allHelpers);
        var sessions=slots.stream().map(slot->{
            var helpers=strings(definitions.get(slot.sessionId()).path("attendancePersonIds")).stream()
                    .map(person->new Helper(person,names.getOrDefault(person,"未取得姓名"))).toList();
            return new Session(slot.sessionId(),slot.title(),slot.capacity(),slot.assigned(),readOnly||!slot.active()
                    || slot.starts()!=null && !now.isBefore(slot.starts()),helpers);
        }).toList();
        var rows=volunteers.isEmpty()?List.<Row>of():rows(id,volunteers,persons,sessions);
        var facts=store.progress(List.of(id)).stream().findFirst().orElseThrow(ActivityManagementDocument::missing);
        var stage=Integer.valueOf(2).equals(activity.getLifecycleStatus()) ? "CANCELLED" : window.ended() ? "ENDED" : "NOT_ENDED";
        var totals=ActivityParticipationManagement.progress(facts,stage,now,false);
        var board=new Board(status.paused(),auto||status.published(),rows.stream().anyMatch(r->!r.draftSessionIds().equals(r.assignedSessionIds())),
                readOnly,sessions,rows,totals);
        var etag=etag(id,status.revision(),volunteers,board);
        return new Snapshot(new Resource(board,etag),owner,status,volunteers,slots,auto);
    }

    private List<Row> rows(long id,List<Volunteer> volunteers,List<String> persons,List<Session> sessions) {
        var assignments=store.placements(id).stream().collect(Collectors.groupingBy(ActivityParticipationMapper.Placement::registrationId));
        var conflicts=store.conflicts(id,persons).stream().collect(Collectors.groupingBy(Conflict::personId,
                Collectors.mapping(Conflict::sessionId,Collectors.toList())));
        var locked=sessions.stream().filter(Session::locked).map(Session::sessionId).collect(Collectors.toSet());
        return volunteers.stream().map(v->{
            var actual=assignments.getOrDefault(v.id(),List.of());
            var assigned=actual.stream().map(ActivityParticipationMapper.Placement::sessionId).sorted().toList();
            var fixed=actual.stream().filter(a->a.locked()||locked.contains(a.sessionId())).map(ActivityParticipationMapper.Placement::sessionId).toList();
            List<String> draft=assigned;
            if(v.draft()!=null) {
                var values=new TreeSet<>(strings(parse(json,v.draft())));
                values.removeAll(locked);
                values.addAll(fixed);
                draft=List.copyOf(values);
            }
            return new Row(String.valueOf(v.id()),v.displayName()==null?"姓名待核实":v.displayName(),
                    strings(parse(json,v.available())),v.maximum(),assigned,draft,conflicts.getOrDefault(v.personId(),List.of()),fixed);
        }).toList();
    }

    private static List<String> strings(JsonNode list) {
        var result=new ArrayList<String>();
        for(var value:list) result.add(value.asText());
        return result;
    }

    private String etag(long id,long revision,List<Volunteer> volunteers,Board board) {
        try {
            var bytes=json.writeValueAsBytes(List.of(id,revision,volunteers.stream().map(Volunteer::version).toList(),board));
            return "\"volunteer-"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))+"\"";
        } catch(NoSuchAlgorithmException|com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new IllegalStateException("Cannot version schedule",error);
        }
    }

    private static ContractProblemException conflict(String reason) {
        return ContractProblemException.conflict("state-conflict",reason);
    }
}
