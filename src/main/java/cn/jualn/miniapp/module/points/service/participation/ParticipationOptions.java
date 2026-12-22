package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;

import cn.jualn.miniapp.module.activity.api.ActivityParticipationOptions;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.numericId;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.CATEGORIES;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class ParticipationOptions {
    private final ServiceHoursAuthorization auth;
    private final CurrentAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ActivityParticipationOptions activities;
    private final ServiceHoursMapper store;
    private final ObjectMapper json;

    public Map<String,Object> list(long actor, String duty, String purpose, String org, String activity,
                                   String category, String q, int limit, String cursor) {
        if (q != null && (q.isBlank() || q.length()>100)) throw invalid("q");
        if (category != null && !CATEGORIES.contains(category)) throw invalid("category");
        if (org == null && !"HOST".equals(purpose)) throw invalid("organizationId");
        if (Set.of("CREDIT","RESPONSIBLE").contains(purpose) && category == null) throw invalid("category");
        people.lock(false);
        var decision = auth.decision(actor);
        if (org == null) {
            if (!Set.of("ACTIVITY_MANAGE","ACTIVITY_EDIT").contains(duty)
                    || !decision.allowsWork(duty,"ACTIVITY","activity:edit")) throw denied();
        } else {
            require(actor,decision,duty,purpose,org,category);
            people.requireOrganization(org);
        }
        var rows = new ArrayList<Map<String,Object>>();
        var now = people.now();
        switch (purpose) {
            case "HOST" -> {
                var units = people.organizations();
                var facts = people.organizationFacts(units);
                for (var unit : units) {
                    var fact = facts.get(unit);
                    if (fact != null && "ACTIVE".equals(fact.status()))
                        rows.add(wire("purpose",purpose,"id",unit,"displayName",fact.name()));
                }
            }
            case "PERSON", "RESPONSIBLE" -> {
                var selected = new ArrayList<String>();
                for (var member : people.registeredRoster(org,now)) {
                    var person = member.personId();
                    if ("RESPONSIBLE".equals(purpose)) {
                        var binding = people.deliveryBinding(person);
                        if (binding == null || binding.userId()==null || !"ACTIVE".equals(binding.status())
                                || !auth.availableScope(auth.decision(binding.userId()),ServiceHoursAuthorization.coordinator(category)).includes(org))
                            continue;
                    }
                    selected.add(person);
                }
                var names = people.personNames(selected);
                for (var person : selected)
                    rows.add(wire("purpose", purpose, "id", person, "displayName", names.get(person)));
            }
            case "COHORT" -> {
                for (var cohort : people.organizationCohorts(org))
                    rows.add(wire("purpose",purpose,"id",cohort.cohortId(),"displayName","第"+cohort.number()+"期",
                            "stageId",cohort.stageId()));
            }
            case "CREDIT" -> {
                var seen = new HashSet<String>();
                for (var option : store.creditOptions(org,shanghaiDate(now))) {
                    if (!seen.add(option.planId())) continue;
                    for (var rule : ServiceCreditChanges.parse(json,option.policy()).path("rules")) {
                        if (category.equals(rule.path("source").asText(rule.path("project").asText())))
                            rows.add(wire("purpose",purpose,"plan",wire("planId",option.planId(),"revisionId",option.revisionId()),
                                    "displayName",option.name(),"rule",rule));
                    }
                }
            }
            case "REGISTRATION" -> {
                if (activity == null) throw invalid("activityId");
                long id = numericId(activity);
                var row = activities.participation(id);
                if (row == null || !org.equals(row.organizationId()) || row.itemId() == null) throw missing();
                var item = store.item(row.itemId(), false);
                if (item == null || category != null && !category.equals(item.category())) throw missing();
                require(actor, decision, duty, purpose, org, item.category());
                var registrations = activities.registrations(id);
                var bound = people.trustedBoundPersons(registrations.stream().map(r -> r.userId()).toList());
                var names = people.personNames(bound.values().stream().distinct().toList());
                var ids = registrations.stream().filter(r -> bound.containsKey(r.userId())).map(r -> r.id()).toList();
                var assigned = new HashSet<Long>();
                for (int start = 0; start < ids.size(); start += 250)
                    store.assignedRegistrations(ids.subList(start, Math.min(start + 250, ids.size())))
                            .forEach(assignment -> assigned.add(assignment.registrationId()));
                for (var registration : registrations) {
                    var person = bound.get(registration.userId());
                    if (person != null) rows.add(wire("purpose", purpose, "registrationId", Long.toString(registration.id()),
                            "displayName", names.get(person), "assigned", assigned.contains(registration.id())));
                }
            }
            default -> throw invalid("purpose");
        }
        return page("participation-options",actor,limit,cursor,duty,purpose,org,activity,category,q)
                .slice(rows.stream().filter(r -> q==null || r.get("displayName").toString().contains(q)).toList());
    }

    private void require(long actor, Decision decision, String code, String purpose, String org, String category) {
        if (Set.of("LEARNING_MANAGE","LEARNING_AUDIENCE_MANAGE","LEARNING_PUBLISH","LEARNING_EDIT").contains(code)) {
            if (!Set.of("PERSON","COHORT").contains(purpose)) throw denied();
            authorization.requireOrganizationWork(actor,org,code,"LEARNING_TASK",
                    "LEARNING_EDIT".equals(code) ? "learning-task:edit" : "learning-task:assign");
            return;
        }
        ServiceHoursAuthorization.Duty duty;
        try { duty = ServiceHoursAuthorization.Duty.valueOf(code); }
        catch (IllegalArgumentException e) { throw invalid("dutyCode"); }
        auth.scope(decision,duty).require(org);
        boolean allowed = switch (duty) {
            case ACTIVITY_ORGANIZATION_MANAGE -> Set.of("HOST","PERSON","COHORT").contains(purpose);
            case VOLUNTEER_COORDINATE, PRACTICE_COORDINATE, DUTY_COORDINATE ->
                    (category == null || ServiceHoursAuthorization.coordinator(category)==duty)
                    && (duty!=DUTY_COORDINATE || !Set.of("HOST","REGISTRATION").contains(purpose));
            case SERVICE_ITEM_MANAGE -> Set.of("CREDIT","RESPONSIBLE").contains(purpose);
            case SERVICE_ROSTER_MANAGE -> Set.of("PERSON","COHORT","REGISTRATION").contains(purpose);
            case SERVICE_HOURS_RECOGNIZE, POINTS_HOURS_REPORT, POINTS_PERSON_HISTORY_REPORT ->
                    Set.of("PERSON","COHORT").contains(purpose);
            case POINTS_POLICY_MANAGE -> Set.of("COHORT","CREDIT").contains(purpose);
            default -> false;
        };
        if (!allowed) throw denied();
    }
}
