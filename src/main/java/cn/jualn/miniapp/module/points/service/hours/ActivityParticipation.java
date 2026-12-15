package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.bo.AdminActivityDetailBO;
import cn.jualn.miniapp.module.activity.bo.AdminActivitySaveBO;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper.Management;
import cn.jualn.miniapp.module.authorization.service.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Item;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Participant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.*;

@Service
@RequiredArgsConstructor
public class ActivityParticipation {
    private final ActivityParticipationMapper db;
    private final ServiceHoursMapper store;
    private final CurrentAuthorization authorization;
    private final ServiceHoursAuthorization scopes;

    public record AdminScope(boolean platform, Map<String,Set<String>> organizations) {}

    public AdminScope adminScope(long actor) {
        var decision = authorization.current(actor);
        boolean platform = decision.allowsAll("ACTIVITY","activity:read");
        var targets = new LinkedHashMap<String,Set<String>>();
        for (var entry : Map.of("ORDINARY", ServiceHoursAuthorization.Duty.ACTIVITY_ORGANIZATION_MANAGE,
                "VOLUNTEERING", ServiceHoursAuthorization.Duty.VOLUNTEER_COORDINATE,
                "SOCIAL_PRACTICE", ServiceHoursAuthorization.Duty.PRACTICE_COORDINATE).entrySet()) {
            var scope = scopes.availableScope(decision,entry.getValue());
            if (!scope.isEmpty()) targets.put(entry.getKey(),scope.organizations());
        }
        if (!platform && targets.isEmpty()) throw denied();
        return new AdminScope(platform,targets);
    }

    public JsonNode owner(long activity) {
        var row = db.management(activity);
        return row == null ? json.createObjectNode().put("type","PLATFORM") : parse(row.management()).path("owner");
    }

    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    private JsonNode parse(String raw) {
        return raw == null ? null : ServiceCreditChanges.parse(json,raw);
    }

    public void require(long actor, long activity, String permission) {
        var current = db.management(activity);
        authorize(actor,current == null ? null : current.organizationId(),
                current == null ? null : parse(current.participationPlan()),permission);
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

    public Management prepare(AdminActivitySaveBO command) {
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
        if (prior != null && !Objects.equals(parse(prior.participationPlan()) == null ? null :
                parse(prior.participationPlan()).path("category").asText(), plan == null ? null : plan.path("category").asText()))
            throw invalid("participationPlan");
        if (prior != null && prior.itemId() != null && !Objects.equals(parse(prior.participationPlan()),plan))
            throw invalid("participationPlan");
        if (plan != null && (platform || !Integer.valueOf(2).equals(command.getRegistrationMode())
                || !Integer.valueOf(1).equals(command.getParticipantMode()))) throw invalid("participationPlan");
        authorize(command.getOperatorId(),org,plan,"activity:edit");
        if (org != null) people.requireOrganization(org);
        var visibility = choice(management,"visibility",Set.of("PUBLIC","ORGANIZATION","PERSONS"));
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
        if (plan != null) validate(plan,org,command.getTitle());
        return new Management(0,org,visibility,management.toString(),plan == null ? null : plan.toString(),
                json.valueToTree(names).toString(),null);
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

    private void validate(JsonNode plan, String org, String title) {
        fields(plan,"category","allocation","responsiblePersonId","credit","sessions");
        var allocation = choice(plan,"allocation",Set.of("AUTO_SINGLE","SELF_SELECT","ASSIGN"));
        var category = choice(plan,"category",Set.of("VOLUNTEERING","SOCIAL_PRACTICE"));
        var sessions = plan.path("sessions");
        if (!sessions.isArray() || sessions.isEmpty() || sessions.size()>100
                || "AUTO_SINGLE".equals(allocation) && sessions.size()!=1) throw invalid("sessions");
        var seen = new HashSet<String>();
        var item = new Item(id(),org,category,title,null,"ACTIVE",store.now());
        var bindings = ServiceCreditChanges.selection(store,json,item,plan.path("credit"),true);
        for (var session : sessions) {
            fields(session,"sessionKey","arrangement","capacity");
            if (!seen.add(text(session,"sessionKey",64))) throw invalid("sessionKey");
            if (session.has("capacity")) minutes(session,"capacity");
            var arrangement = ServiceHoursService.arrangement(item.id(),session.path("arrangement"));
            for (var binding : bindings)
                if (store.creditRule(binding.revisionId()).effectiveFrom().isAfter(arrangement.from())) throw invalid("credit");
        }
        if (plan.has("responsiblePersonId")) {
            var person = id(plan,"responsiblePersonId");
            if (people.cycle(person,org,people.now()) == null) throw missing();
            var binding = people.deliveryBinding(person);
            if (binding == null || binding.userId()==null) throw missing();
            if (!"ACTIVE".equals(binding.status())) throw missing();
            scopes.scope(authorization.current(binding.userId()),ServiceHoursAuthorization.coordinator(category)).require(org);
        }
    }

    public void validateAudience(long activity, JsonNode audience) {
        var row = db.management(activity);
        if (row==null || row.organizationId()==null || audience==null) return;
        var org = row.organizationId();
        for (var target : audience.path("organizationIds")) if (!org.equals(target.asText())) throw denied();
        for (var person : audience.path("personIds"))
            if (people.cycle(person.asText(),org,people.now())==null) throw missing();
        for (var id : audience.path("cohortIds")) {
            var cohort = store.reportCohort(id.asText());
            if (cohort==null || !org.equals(cohort.organizationId())) throw missing();
        }
    }

    public void save(long activity, Management value) {
        if (value != null) db.save(new Management(activity,value.organizationId(),value.visibility(),value.management(),
                value.participationPlan(),value.unitNames(),null));
    }

    public void verifyTimeline(long activity, List<cn.jualn.miniapp.module.timeline.bo.TimelineFactBO> timeline) {
        var row = db.management(activity);
        if (row == null || row.participationPlan() == null) return;
        var main = timeline.stream().filter(node -> "ACTIVITY_START".equals(node.getNodeType())
                && node.getStartTime()!=null).toList();
        if (main.size()!=1) throw invalid("timeline");
        var node = main.get(0);
        var from = node.getStartTime().toLocalDate();
        var through = node.getEndTime()==null ? null : node.getEndTime().toLocalDate();
        var dates = new TreeSet<java.time.LocalDate>();
        for (var session : parse(row.participationPlan()).path("sessions"))
            dates.add(java.time.LocalDate.parse(session.at("/arrangement/date").asText()));
        if (!dates.first().equals(from) || through != null && dates.last().isAfter(through)) throw invalid("timeline");
    }

    public void publish(Activity activity, long actor) {
        var row = db.management(activity.getId());
        if (row == null || row.participationPlan() == null || row.itemId() != null) return;
        var plan = parse(row.participationPlan());
        validate(plan,row.organizationId(),activity.getTitle());
        var item = new Item(id(),row.organizationId(),plan.path("category").asText(),activity.getTitle(),
                activity.getId(),"ACTIVE",store.now());
        store.insertItem(item,actor);
        store.setCredit(item.id(),plan.path("credit").toString());
        if (db.bind(activity.getId(),item.id()) != 1) throw ContractProblemException.preconditionFailed();
        for (var def : plan.path("sessions")) {
            var session = ServiceHoursService.arrangement(item.id(),def.path("arrangement"));
            store.insertSession(session,actor);
            db.bindSession(activity.getId(),def.path("sessionKey").asText(),session.id(),
                    def.has("capacity") ? def.path("capacity").intValue() : null);
        }
    }

    public void detail(AdminActivityDetailBO value) {
        var row = db.management(value.getId());
        if (row == null) return;
        value.setManagement(parse(row.management()));
        value.setParticipationPlan(parse(row.participationPlan()));
        value.setServiceItemId(row.itemId());
        if (row.itemId() != null) value.setSessionBindings(db.bindings(value.getId()).stream()
                .map(b -> Map.of("sessionKey",b.sessionKey(),"sessionId",b.sessionId())).toList());
    }

    public record Audience(String person, List<String> organizations) {}

    @Transactional(readOnly = true)
    public Audience audience(Long user) {
        if (user == null || user <= 0) return new Audience(null,List.of());
        var person = people.trustedBoundPerson(user);
        return person == null ? new Audience(null,List.of())
                : new Audience(person,List.copyOf(people.positiveOrganizations(person,people.now())));
    }

    @Transactional(readOnly = true)
    public boolean visible(long activity, Long user) {
        var row = db.management(activity);
        if (row == null || "PUBLIC".equals(row.visibility())) return true;
        if (user == null || user<=0) return false;
        var person = people.trustedBoundPerson(user);
        if (person == null) return false;
        var config = parse(row.management());
        if (row.organizationId()!=null && people.cycle(person,row.organizationId(),people.now())==null) return false;
        if ("ORGANIZATION".equals(row.visibility()))
            return people.cycle(person,id(config,"visibleOrganizationId"),people.now())!=null;
        return "PERSONS".equals(row.visibility()) && ids(config,"visiblePersonIds",1000).contains(person);
    }

    @Transactional(readOnly = true)
    public void requireVisible(long activity, Long user) {
        if (!visible(activity,user)) throw missing();
    }

    public JsonNode units(long activity) {
        var row = db.management(activity);
        if (row == null) return null;
        var names = (com.fasterxml.jackson.databind.node.ObjectNode)parse(row.unitNames());
        names.put("organizationOnly",!"PUBLIC".equals(row.visibility()));
        return names;
    }

    public JsonNode publicPlan(long activity) {
        var row = db.management(activity);
        if (row == null || row.itemId() == null) return null;
        var plan = parse(row.participationPlan());
        var sessions = new ArrayList<Map<String,Object>>();
        var allocation = plan.path("allocation").asText();
        for (var binding : db.bindings(activity)) {
            var session = store.session(binding.sessionId(),false);
            if (session == null || !"ACTIVE".equals(session.status())) continue;
            var view = ServiceHoursService.view(session);
            sessions.add(wire("sessionId",session.id(),"title",session.title(),"date",session.from().toString(),
                    "attendanceRule",view.get("attendanceRule"),"estimatedMinutes",session.fixedMinutes(),
                    "selectable","SELF_SELECT".equals(allocation) && !store.full(session.id())));
        }
        return json.valueToTree(wire("category",plan.path("category"),"allocation",allocation,"sessions",sessions,
                "creditEnabled",parse(store.credit(row.itemId())).path("enabled").asBoolean()));
    }

    public void assign(long activity, long registration, long user, String requested) {
        var row = db.management(activity);
        if (row == null || row.participationPlan()==null) {
            if (requested!=null) throw invalid("sessionId");
            return;
        }
        var person = people.trustedBoundPerson(user);
        if (person == null) throw denied();
        if (row.itemId()==null) throw state("参与事项尚未发布");
        var mode = parse(row.participationPlan()).path("allocation").asText();
        if ("SELF_SELECT".equals(mode) != (requested!=null)) throw invalid("sessionId");
        if ("ASSIGN".equals(mode)) return;
        var binding = db.bindings(activity).stream().filter(b -> requested==null || b.sessionId().equals(requested))
                .findFirst().orElseThrow(() -> invalid("sessionId"));
        var item = store.item(row.itemId(),true);
        var session = store.session(binding.sessionId(),true);
        if (item==null || session==null || !item.id().equals(session.itemId()) || !"ACTIVE".equals(item.status())
                || !"ACTIVE".equals(session.status()) || store.full(session.id()))
            throw ContractProblemException.conflict("registration-state-conflict","场次已满或已停用");
        if (db.assigned(registration)!=null) throw ContractProblemException.conflict("registration-state-conflict","原安排已有参与事实");
        if (store.participant(session.id(),person)!=null) {
            if (db.restore(session.id(),person,registration)!=1)
                throw ContractProblemException.conflict("registration-state-conflict","场次已有参与事实");
        } else {
            store.insertParticipant(new Participant(session.id(),person,people.personName(person),"ACTIVITY_REGISTRATION",
                    registration,"ASSIGNED",null,null,1,null),user);
        }
    }

    public String assigned(long registration) { return db.assigned(registration); }

    public void release(long activity, long registration) {
        var row = db.management(activity);
        if (row != null && row.participationPlan()!=null && !"ASSIGN".equals(parse(row.participationPlan()).path("allocation").asText()))
            db.release(registration);
    }
}
