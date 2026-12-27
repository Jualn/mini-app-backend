package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityDetail;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityListItem;
import cn.jualn.miniapp.module.activity.model.management.VolunteerProgress;
import cn.jualn.miniapp.module.activity.model.query.ActivityDetail;
import cn.jualn.miniapp.module.activity.model.management.ActivityDraftCommand;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper.Management;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.activity.model.ActivityAdminScope;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;

import static cn.jualn.miniapp.module.activity.service.participation.ActivityManagementDocument.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
public class ActivityParticipationManagement {
    private final ActivityParticipationMapper db;
    private final ActivityServiceParticipation serviceHours;
    private final CurrentAuthorization authorization;

    public ActivityAdminScope adminScope(long actor) {
        var decision = authorization.current(actor);
        boolean platform = decision.allowsAll("ACTIVITY","activity:read");
        if (!decision.accountEligible() || decision.source() != Source.ASSIGNMENT) throw denied();
        var targets = new LinkedHashMap<String,Set<String>>();
        for (var entry : Map.of(
                "ORDINARY", new ManagementDuty("ACTIVITY_ORGANIZATION_MANAGE", "ACTIVITY", "activity:organization-manage"),
                "VOLUNTEERING", new ManagementDuty("VOLUNTEER_COORDINATE", "POINTS", "points:volunteer-coordinate"),
                "SOCIAL_PRACTICE", new ManagementDuty("PRACTICE_COORDINATE", "POINTS", "points:practice-coordinate")).entrySet()) {
            var duty = entry.getValue();
            if (decision.allowsWork(duty.code(), duty.namespace(), duty.permission())) {
                targets.put(entry.getKey(), Set.of());
                continue;
            }
            var organizations = decision.organizationsForDuty(duty.code(), duty.namespace(), duty.permission());
            if (!organizations.isEmpty()) targets.put(entry.getKey(), organizations);
        }
        if (!platform && targets.isEmpty()) throw denied();
        return new ActivityAdminScope(platform,targets);
    }

    private record ManagementDuty(String code, String namespace, String permission) {}

    public Map<Long,JsonNode> owners(List<Long> ids) {
        var owners = new HashMap<Long,JsonNode>();
        if (!ids.isEmpty()) for(var row:db.owners(ids)) owners.put(row.activityId(),parse(json,row.owner()));
        for(long activity:ids) owners.putIfAbsent(activity,json.createObjectNode().put("type","PLATFORM"));
        return owners;
    }

    public void addVolunteerProgress(List<AdminActivityListItem> items, java.time.LocalDateTime utcNow) {
        if (items.isEmpty()) return;
        var rows = new HashMap<Long,AdminActivityListItem>();
        for(var item:items) rows.put(item.getId(),item);
        for(var stats:db.progress(List.copyOf(rows.keySet()))) {
            var item = rows.get(stats.activityId());
            item.setVolunteerSummary(progress(stats,item.getStageState(),utcNow,true));
        }
    }

    static VolunteerProgress progress(ActivityParticipationMapper.Progress stats,String stage,
                                      java.time.LocalDateTime utcNow,boolean listing) {
        String reason;
        if ("CANCELLED".equals(stage)) reason="CANCELLED";
        else if (!"ENDED".equals(stage)) reason="NOT_ENDED";
        else if (stats.registered()==0) reason="NO_REGISTRATIONS";
        else if (stats.assigned()==0) reason="NO_ASSIGNMENTS";
        else if (stats.lastClose()!=null && utcNow.isBefore(stats.lastClose())) reason="SESSION_NOT_ENDED";
        else if (stats.pending()!=0) reason="PENDING";
        else reason="COMPLETED";
        return new VolunteerProgress(stats.registered(),stats.attended(),stats.attendance(),stats.minutes(),stats.pending(),
                stats.assigned(),stats.absent(),"COMPLETED".equals(reason),reason,listing?stats.paused():null,
                listing?stats.drafts():null,listing?stats.published():null,listing?stats.multiSession():null);
    }

    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    public void require(long actor, long activity, String permission) {
        var current = db.management(activity);
        authorize(actor,current == null ? null : current.organizationId(),
                current == null ? null : parse(json, current.participationPlan()),permission);
    }

    private void authorize(long actor, String org, JsonNode plan, String permission) {
        if (org == null) {
            authorization.require(actor,"ACTIVITY",permission);
        } else if (plan == null) {
            authorization.requireOrganizationWork(actor,org,"ACTIVITY_ORGANIZATION_MANAGE","ACTIVITY","activity:organization-manage");
        } else {
            boolean volunteer = "VOLUNTEERING".equals(choice(plan,"category",Set.of("VOLUNTEERING","SOCIAL_PRACTICE")));
            authorization.requireOrganizationWork(actor,org,volunteer ? "VOLUNTEER_COORDINATE" : "PRACTICE_COORDINATE",
                    "POINTS",volunteer ? "points:volunteer-coordinate" : "points:practice-coordinate");
        }
    }

    public record PreparedManagement(String organizationId, String visibility, String management,
                                     String participationPlan, String unitNames) {}

    public PreparedManagement prepare(ActivityDraftCommand command) {
        var management = command.getManagement();
        var plan = command.getParticipationPlan();
        var prior = command.getId() == null ? null : db.management(command.getId());
        if (command.getId() != null) require(command.getOperatorId(),command.getId(),"activity:edit");
        if (management == null) {
            if (prior != null || plan != null) throw invalid("management");
            authorization.require(command.getOperatorId(),"ACTIVITY","activity:edit");
            return null;
        }
        fields(management,"owner","hosts","organizers","visibility","visibleOrganizationId","visiblePersonIds");
        var owner = management.path("owner");
        boolean platform = "PLATFORM".equals(choice(owner,"type",Set.of("PLATFORM","ORGANIZATION")));
        if (platform) fields(owner,"type"); else fields(owner,"type","organizationId");
        var org = platform ? null : id(owner,"organizationId");
        if (command.getId() != null && !Objects.equals(org,prior == null ? null : prior.organizationId()))
            throw invalid("owner");
        if (prior != null && !Objects.equals(parse(json, prior.participationPlan()) == null ? null :
                parse(json, prior.participationPlan()).path("category").asText(), plan == null ? null : plan.path("category").asText()))
            throw invalid("participationPlan");
        if (prior != null && prior.itemId() != null && !Objects.equals(parse(json, prior.participationPlan()),plan))
            throw invalid("participationPlan");
        if (plan != null && (platform || !Integer.valueOf(2).equals(command.getRegistrationMode())
                || !Integer.valueOf(1).equals(command.getParticipantMode()))) throw invalid("participationPlan");
        authorize(command.getOperatorId(),org,plan,"activity:edit");
        if (org != null) people.requireOrganization(org);
        var visibility = choice(management,"visibility",Set.of("PUBLIC","ORGANIZATION","PERSONS"));
        if (plan != null && "VOLUNTEERING".equals(plan.path("category").asText()) && "PUBLIC".equals(visibility)
                && (prior == null || prior.itemId() == null || !"PUBLIC".equals(prior.visibility()))) throw invalid("visibility");
        if ("ORGANIZATION".equals(visibility) != management.has("visibleOrganizationId")
                || "PERSONS".equals(visibility) != management.has("visiblePersonIds")) throw invalid("visibility");
        if ("ORGANIZATION".equals(visibility)) {
            var target = id(management,"visibleOrganizationId");
            if (org != null && !org.equals(target)) throw denied();
            people.requireOrganization(target);
        }
        if ("PERSONS".equals(visibility)) {
            for (var person : ids(management,"visiblePersonIds",1000)) {
                people.requirePerson(person);
                if (org != null && people.cycle(person,org,people.now()) == null) throw missing();
            }
        }
        var names = wire("hostNames",names(management.path("hosts")),
                "coOrganizerNames",management.has("organizers") ? names(management.path("organizers")) : null);
        if (plan != null) {
            var validated = ActivityParticipationPlan.validated(plan, org, serviceHours);
            if (prior == null || prior.itemId() == null) validateHelpers(validated,org);
        }
        return new PreparedManagement(org,visibility,management.toString(),plan == null ? null : plan.toString(),
                json.valueToTree(names).toString());
    }

    private List<String> names(JsonNode units) {
        if (!units.isArray() || units.isEmpty() || units.size()>20) throw invalid("hosts");
        var seen = new HashSet<JsonNode>();
        var result = new ArrayList<String>();
        for (var unit : units) {
            if (!seen.add(unit)) throw invalid("hosts");
            if (unit.has("name")) {
                fields(unit,"name");
                result.add(text(unit,"name",200));
            } else {
                fields(unit,"organizationId");
                var org = id(unit,"organizationId");
                people.requireOrganization(org);
                result.add(people.organizationFact(org).name());
            }
        }
        return result;
    }

    public boolean internalVolunteer(long activity) {
        var row=db.management(activity);
        return row!=null && row.organizationId()!=null && ("ORGANIZATION".equals(row.visibility()) || "PERSONS".equals(row.visibility()))
                && row.participationPlan()!=null && "VOLUNTEERING".equals(parse(json,row.participationPlan()).path("category").asText());
    }

    public void validateAudience(long activity, JsonNode audience) {
        var row = db.management(activity);
        if (row==null || row.organizationId()==null || audience==null) return;
        var org = row.organizationId();
        for (var target : audience.path("organizationIds")) if (!org.equals(target.asText())) throw denied();
        for (var person : audience.path("personIds"))
            if (people.cycle(person.asText(),org,people.now())==null) throw missing();
        for (var id : audience.path("cohortIds")) {
            var cohort = people.cohort(id.asText());
            if (cohort==null || !org.equals(cohort.organizationId())) throw missing();
        }
    }

    public void save(long activity, PreparedManagement value) {
        if (value != null) db.save(new Management(activity,value.organizationId(),value.visibility(),value.management(),
                value.participationPlan(),value.unitNames(),null));
    }

    public void verifyTimeline(long activity, List<cn.jualn.miniapp.module.timeline.model.TimelineFact> timeline) {
        var row = db.management(activity);
        if (row == null || row.participationPlan() == null) return;
        var main = timeline.stream().filter(node -> "ACTIVITY_START".equals(node.getNodeType())
                && node.getStartTime()!=null).toList();
        if (main.size()!=1) throw invalid("timeline");
        var node = main.get(0);
        var from = node.getStartTime().toLocalDate();
        var through = node.getEndTime()==null ? null : node.getEndTime().toLocalDate();
        var dates = new TreeSet<java.time.LocalDate>();
        for (var session : parse(json, row.participationPlan()).path("sessions"))
            dates.add(java.time.LocalDate.parse(session.at("/arrangement/date").asText()));
        if (!dates.first().equals(from) || through != null && dates.last().isAfter(through)) throw invalid("timeline");
    }

    private void validateHelpers(ActivityParticipationPlan plan,String org) {
        var helpers = plan.sessions().stream().filter(s -> s.window()!=null)
                .flatMap(s -> s.window().helpers().stream()).distinct().toList();
        if (!serviceHours.validAttendancePeople(org,helpers)) throw invalid("attendancePersonIds");
    }

    public void publish(Activity activity, long actor) {
        var row = db.management(activity.getId());
        if (row == null || row.participationPlan() == null || row.itemId() != null) return;
        var plan = ActivityParticipationPlan.validated(parse(json, row.participationPlan()), row.organizationId(),
                serviceHours);
        if ("VOLUNTEERING".equals(plan.category()) && "PUBLIC".equals(row.visibility())) throw invalid("visibility");
        validateHelpers(plan,row.organizationId());
        for (var slot:plan.sessions()) {
            if (slot.window()!=null && slot.window().starts()==null && (!"MANUAL".equals(slot.window().method())
                    || "ASSIGN".equals(parse(json,row.participationPlan()).path("allocation").asText()))) throw invalid("startsAt");
        }
        var itemId = serviceHours.createItem(row.organizationId(), activity.getTitle(), activity.getId(), actor,
                plan.category(), plan.credit());
        if (db.bind(activity.getId(), itemId) != 1) throw ContractProblemException.preconditionFailed();
        for (var definition : plan.sessions()) {
            var sessionId = serviceHours.createSession(itemId, actor, definition.arrangement());
            if (definition.window()!=null) serviceHours.configureVolunteer(sessionId,definition.window());
            db.bindSession(activity.getId(), definition.key(), sessionId, definition.capacity());
        }
    }

    public void detail(AdminActivityDetail value) {
        var row = db.management(value.getId());
        if (row == null) return;
        value.setManagement(parse(json, row.management()));
        value.setParticipationPlan(parse(json, row.participationPlan()));
        value.setServiceItemId(row.itemId());
        if (value.getParticipationPlan()!=null && "VOLUNTEERING".equals(value.getParticipationPlan().path("category").asText())) {
            var assigned=new LinkedHashSet<String>();
            for (var session:value.getParticipationPlan().path("sessions"))
                session.path("attendancePersonIds").forEach(person -> assigned.add(person.asText()));
            var names=people.personNames(List.copyOf(assigned));
            value.setAttendancePeople(assigned.stream().map(person -> Map.of("personId", person,
                    "displayName", names.getOrDefault(person, "姓名待核实"))).toList());
        }
        if (row.itemId() != null) value.setSessionBindings(db.bindings(value.getId()).stream()
                .map(b -> Map.of("sessionKey",b.sessionKey(),"sessionId",b.sessionId())).toList());
    }

    public Map<Long, JsonNode> unitsByActivity(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        Map<Long, JsonNode> units = new HashMap<>();
        for (var row : db.units(ids)) units.put(row.activityId(), units(row.unitNames(), row.visibility()));
        return units;
    }

    private JsonNode units(String unitNames, String visibility) {
        var names = (com.fasterxml.jackson.databind.node.ObjectNode) parse(json, unitNames);
        names.put("organizationOnly", !"PUBLIC".equals(visibility));
        return names;
    }

    public void publicDetail(long activity, ActivityDetail detail) {
        var row = db.management(activity);
        detail.setUnits(row == null ? null : units(row.unitNames(), row.visibility()));
        detail.setParticipation(row == null || row.itemId() == null ? null : publicPlan(row));
    }

    private JsonNode publicPlan(Management row) {
        var plan = parse(json, row.participationPlan());
        var sessions = new ArrayList<Map<String,Object>>();
        var allocation = plan.path("allocation").asText();
        boolean volunteer = "VOLUNTEERING".equals(plan.path("category").asText());
        var definitions = volunteer ? definitions(row.activityId(),plan) : Map.<String,JsonNode>of();
        for (var session : serviceHours.sessionViews(row.activityId(), "SELF_SELECT".equals(allocation))) {
            var rule = session.attendanceRule();
            var slot = definitions.get(session.sessionId());
            sessions.add(wire("sessionId", session.sessionId(),
                    "startsAt",slot==null?null:slot.get("startsAt"),"endsAt",slot==null?null:slot.get("endsAt"),
                    "location",slot==null?null:slot.get("location"),"attendanceMethod",slot==null?null:slot.get("attendanceMethod"), "title", session.title(),
                    "date", session.date(), "attendanceRule", wire("mode", rule.mode(), "minutes", rule.minutes(),
                            "startsAt", rule.startsAt(), "endsAt", rule.endsAt()),
                    "estimatedMinutes", session.estimatedMinutes(), "selectable", session.selectable()));
        }
        return json.valueToTree(wire("category",plan.path("category"),"allocation",allocation,"sessions",sessions,
                "recruitmentPaused",volunteer?db.scheduling(row.activityId()).paused():null,
                "creditEnabled",serviceHours.creditEnabled(row.itemId())));
    }

    Map<String,JsonNode> definitions(long activity, JsonNode plan) {
        Map<String,JsonNode> byKey = new HashMap<>();
        for (var definition:plan.path("sessions")) byKey.put(definition.path("sessionKey").asText(),definition);
        Map<String,JsonNode> result=new LinkedHashMap<>();
        for (var binding:db.bindings(activity)) result.put(binding.sessionId(),byKey.get(binding.sessionKey()));
        return result;
    }

    public Map<Long,List<String>> placements(List<Long> registrations) {
        if (registrations.isEmpty()) return Map.of();
        Map<Long,List<String>> result = new HashMap<>();
        for (var value:db.myPlacements(registrations))
            result.computeIfAbsent(value.registrationId(), ignored->new ArrayList<>()).add(value.sessionId());
        return result;
    }

    public void assign(long activity, long registration, long user, String requested) {
        assign(activity,registration,user,requested,null,null);
    }

    public void assign(long activity, long registration, long user, String requested, List<String> offered,Integer maximum) {
        var row = db.management(activity);
        if (row == null || row.participationPlan()==null) {
            if (requested!=null || offered!=null || maximum!=null) throw invalid("sessionId");
            return;
        }
        var person = people.trustedBoundPerson(user);
        if (person == null) throw denied();
        if (row.itemId()==null) throw state("参与事项尚未发布");
        var plan = parse(json, row.participationPlan());
        var mode = plan.path("allocation").asText();
        if ("VOLUNTEERING".equals(plan.path("category").asText())) {
            if (db.scheduling(activity).paused()) throw ContractProblemException.conflict("registration-not-open","招募已停止");
            if ("ASSIGN".equals(mode)) {
                if (requested!=null) throw invalid("sessionId");
                if (db.submitted(activity)>500) throw ContractProblemException.conflict("activity-full","报名人数已满");
                saveAvailability(row,registration,person,offered,maximum,null);
                return;
            }
            serviceHours.lockCalendars(List.of(person));
            if (!db.conflicts(activity,List.of(person)).isEmpty())
                throw ContractProblemException.conflict("registration-state-conflict","与已有服务时间冲突");
            var slot = db.slots(activity).get(0);
            if (requested!=null || offered!=null || maximum!=null || !"AUTO_SINGLE".equals(mode)) throw invalid("sessionId");
            if (slot.starts()!=null && !db.utcNow().isBefore(slot.starts()))
                throw ContractProblemException.conflict("registration-not-open","服务已开始");
            serviceHours.assign(row.itemId(),slot.sessionId(),person,registration,user);
            return;
        }
        if (offered!=null || maximum!=null) throw invalid("availableSessionIds");
        if ("SELF_SELECT".equals(mode) != (requested!=null)) throw invalid("sessionId");
        if ("ASSIGN".equals(mode)) return;
        var binding = db.bindings(activity).stream().filter(b -> requested==null || b.sessionId().equals(requested))
                .findFirst().orElseThrow(() -> invalid("sessionId"));
        serviceHours.assign(row.itemId(),binding.sessionId(),person,registration,user);
    }

    public boolean changeAvailability(cn.jualn.miniapp.module.activity.entity.ActivityRegistration record,
                                   List<String> offered,Integer maximum,boolean open) {
        if (record.getAvailableSessions()==null) {
            if (offered!=null || maximum!=null) throw invalid("availableSessionIds");
            return false;
        }
        var row = db.management(record.getActivityId());
        if (row==null || row.itemId()==null || row.participationPlan()==null) throw missing();
        var plan=parse(json,row.participationPlan());
        if (!"ASSIGN".equals(plan.path("allocation").asText()) ||
                !"VOLUNTEERING".equals(plan.path("category").asText())) throw missing();
        people.lock(false);
        var person = people.trustedBoundPerson(record.getUserId());
        if(person==null || !person.equals(record.getVolunteerPersonId())) throw denied();
        var original = json.convertValue(parse(json,record.getAvailableSessions()),String[].class);
        boolean expanding = offered!=null && (!List.of(original).containsAll(offered)
                || record.getMaxSessions()!=null && (maximum==null || maximum>record.getMaxSessions()));
        if ((!open || db.scheduling(row.activityId()).paused()) && expanding)
            throw ContractProblemException.conflict("registration-not-open","招募已停止，仅允许缩减可参与范围");
        saveAvailability(row,record.getId(),person,offered,maximum,List.of(original));
        return expanding;
    }

    private void saveAvailability(Management row,long registration,String person,List<String> offered,Integer maximum,
                                  List<String> original) {
        if (offered==null || (offered.isEmpty() && original==null) || offered.size()>100 || new HashSet<>(offered).size()!=offered.size()
                || maximum!=null && (maximum<1 || maximum>100)) throw invalid("availableSessionIds");
        var slots = db.slots(row.activityId());
        if (!slots.stream().map(s->s.sessionId()).toList().containsAll(offered)) throw invalid("availableSessionIds");
        var now = db.utcNow();
        for (var slot:slots) {
            boolean selected = offered.contains(slot.sessionId());
            if (selected != (original!=null && original.contains(slot.sessionId())) &&
                    (!slot.active() || !now.isBefore(slot.starts()))) throw ContractProblemException.conflict(
                    "registration-state-conflict","不可变更已开始或已取消的场次");
        }
        String draft = null;
        if (original!=null) {
            var previousDraft=db.draft(registration);
            if(previousDraft!=null) {
                var kept=new ArrayList<String>();
                for(var node:parse(json,previousDraft)) if(offered.contains(node.asText())) kept.add(node.asText());
                if(maximum==null || kept.size()<=maximum) draft=json.valueToTree(kept).toString();
            }
            var removed=new ArrayList<ActivityServiceParticipation.Placement>();
            var assigned=db.myPlacements(List.of(registration));
            for (var entry:assigned) if (!offered.contains(entry.sessionId())) {
                if (entry.locked()) throw ContractProblemException.conflict("registration-cancellation-closed","已有参与事实");
                removed.add(new ActivityServiceParticipation.Placement(entry.sessionId(),person,null,registration));
            }
            if (maximum!=null && assigned.size()-removed.size()>maximum) throw ContractProblemException.conflict(
                    "registration-state-conflict","请先缩减至可参加的场次");
            if (draft!=null) {
                var retained = assigned.stream().map(ActivityParticipationMapper.Placement::sessionId)
                        .filter(offered::contains).sorted().toList();
                if (json.valueToTree(retained).equals(parse(json,draft))) draft=null;
            }
            serviceHours.replacePlacements(row.itemId(),0,removed,List.of());
        }
        db.setAvailability(registration,person,json.valueToTree(offered).toString(),maximum,draft);
    }

    public Map<Long, String> assignedSessions(List<Long> registrations) {
        return serviceHours.assignedSessions(registrations);
    }

    public String assigned(long registration) { return serviceHours.assigned(registration); }

    public void release(long activity, long registration) {
        var row = db.management(activity);
        if (row != null && row.participationPlan()!=null)
        {
            if("VOLUNTEERING".equals(parse(json,row.participationPlan()).path("category").asText())){
                var actual=db.myPlacements(List.of(registration));
                var now=db.utcNow();
                for(var slot:db.slots(activity))
                    if(slot.starts()!=null && !now.isBefore(slot.starts()) && actual.stream().anyMatch(a->a.sessionId().equals(slot.sessionId())))
                        throw ContractProblemException.conflict("registration-cancellation-closed","已有场次开始");
            }
            serviceHours.release(registration);
        }
    }

}
