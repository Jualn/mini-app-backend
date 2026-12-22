package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityDetail;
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

    public JsonNode owner(long activity) {
        var row = db.management(activity);
        return row == null ? json.createObjectNode().put("type","PLATFORM") : parse(json, row.management()).path("owner");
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
        if (plan != null) ActivityParticipationPlan.validated(plan, org, serviceHours);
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

    public void publish(Activity activity, long actor) {
        var row = db.management(activity.getId());
        if (row == null || row.participationPlan() == null || row.itemId() != null) return;
        var plan = ActivityParticipationPlan.validated(parse(json, row.participationPlan()), row.organizationId(),
                serviceHours);
        var itemId = serviceHours.createItem(row.organizationId(), activity.getTitle(), activity.getId(), actor,
                plan.category(), plan.credit());
        if (db.bind(activity.getId(), itemId) != 1) throw ContractProblemException.preconditionFailed();
        for (var definition : plan.sessions()) {
            var sessionId = serviceHours.createSession(itemId, actor, definition.arrangement());
            db.bindSession(activity.getId(), definition.key(), sessionId, definition.capacity());
        }
    }

    public void detail(AdminActivityDetail value) {
        var row = db.management(value.getId());
        if (row == null) return;
        value.setManagement(parse(json, row.management()));
        value.setParticipationPlan(parse(json, row.participationPlan()));
        value.setServiceItemId(row.itemId());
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
        for (var session : serviceHours.sessionViews(row.activityId(), "SELF_SELECT".equals(allocation))) {
            var rule = session.attendanceRule();
            sessions.add(wire("sessionId", session.sessionId(), "title", session.title(),
                    "date", session.date(), "attendanceRule", wire("mode", rule.mode(), "minutes", rule.minutes(),
                            "startsAt", rule.startsAt(), "endsAt", rule.endsAt()),
                    "estimatedMinutes", session.estimatedMinutes(), "selectable", session.selectable()));
        }
        return json.valueToTree(wire("category",plan.path("category"),"allocation",allocation,"sessions",sessions,
                "creditEnabled",serviceHours.creditEnabled(row.itemId())));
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
        var mode = parse(json, row.participationPlan()).path("allocation").asText();
        if ("SELF_SELECT".equals(mode) != (requested!=null)) throw invalid("sessionId");
        if ("ASSIGN".equals(mode)) return;
        var binding = db.bindings(activity).stream().filter(b -> requested==null || b.sessionId().equals(requested))
                .findFirst().orElseThrow(() -> invalid("sessionId"));
        serviceHours.assign(row.itemId(),binding.sessionId(),person,registration,user);
    }

    public Map<Long, String> assignedSessions(List<Long> registrations) {
        return serviceHours.assignedSessions(registrations);
    }

    public String assigned(long registration) { return serviceHours.assigned(registration); }

    public void release(long activity, long registration) {
        var row = db.management(activity);
        if (row != null && row.participationPlan()!=null && !"ASSIGN".equals(parse(json, row.participationPlan()).path("allocation").asText()))
            serviceHours.release(registration);
    }

}
