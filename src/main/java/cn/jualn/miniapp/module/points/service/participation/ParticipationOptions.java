package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.person.service.access.BusinessPersonCandidateReader;
import com.fasterxml.jackson.databind.JsonNode;
import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;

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
import org.springframework.http.HttpStatus;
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
    private final BusinessPersonCandidateReader candidates;

    public Map<String,Object> list(long actor, String duty, String purpose, String org, String activity,
                                   String category, String q, String sessionId, int limit, String cursor,
                                   List<String> personIds) {
        if (personIds != null && (!"ATTENDANCE".equals(purpose) || personIds.isEmpty() || personIds.size()>100
                || personIds.stream().anyMatch(id->id==null || id.isBlank() || id.length()>128)
                || new HashSet<>(personIds).size()!=personIds.size())) throw invalid("personIds");
        if ("ATTENDANCE".equals(purpose) && !("VOLUNTEER_COORDINATE".equals(duty) && "VOLUNTEERING".equals(category)
                || "DUTY_COORDINATE".equals(duty) && "DUTY_SERVICE".equals(category))) throw denied();
        if ("REGISTRATION".equals(purpose)) {
            if (sessionId==null || sessionId.isBlank() || sessionId.length()>128) throw invalid("sessionId");
            if (!"PRACTICE_COORDINATE".equals(duty) && !"SERVICE_ROSTER_MANAGE".equals(duty)) throw denied();
            if (!"SOCIAL_PRACTICE".equals(category)) throw invalid("category");
        } else if (sessionId!=null) throw invalid("sessionId");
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
            case "ATTENDANCE" -> {
                var candidates = personIds==null ? people.registeredRoster(org,now).stream().map(r->r.personId()).toList()
                        : personIds;
                var selected=cn.jualn.miniapp.module.points.service.hours.ServiceAttendance
                        .eligibleHelpers(people,org,candidates,now);
                var names=people.personNames(selected);
                for(String person:selected) {
                    var name=names.get(person);
                    if(name!=null && (q==null || name.contains(q))) rows.add(wire("purpose",purpose,"id",person,"displayName",name));
                }
                return page("participation-options",actor,limit,cursor,duty,purpose,org,category,q,personIds).slice(rows);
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
                if (!store.practiceRoster(id,org,row.itemId(),sessionId)) throw missing();
                if (limit<1 || limit>100) throw invalid("limit");
                String group = "practice-roster-" + hash(actor + ":" + Arrays.toString(
                        new Object[]{duty, org, activity, sessionId, category, q})).substring(0,16);
                Long after = AdminIdCursorCodec.decode(cursor,group);
                var window = activities.registrationCandidates(id,q,after,limit+1);
                boolean more = window.size() > limit;
                var registrations = more ? window.subList(0, limit) : window;
                var bound = people.trustedBoundPersons(registrations.stream().map(r -> r.userId()).toList());
                if (registrations.stream().anyMatch(r -> !Objects.equals(r.personId(), bound.get(r.userId()))))
                    throw ContractProblemException.serviceUnavailable("报名人员绑定核对未完成");
                var ids = registrations.stream().map(r -> r.id()).toList();
                Set<Long> assigned = ids.isEmpty() ? Set.of() : new HashSet<>(store.rosterRegistrations(sessionId,ids));
                for (var registration : registrations) {
                    rows.add(wire("purpose",purpose,"registrationId",Long.toString(registration.id()),
                            "displayName",registration.displayName(),"assigned",assigned.contains(registration.id())));
                }
                var result = new LinkedHashMap<String, Object>();
                result.put("items",rows);
                result.put("nextCursor",more ? AdminIdCursorCodec.encode(group,registrations.get(registrations.size()-1).id()) : null);
                return result;
            }
            default -> throw invalid("purpose");
        }
        return page("participation-options",actor,limit,cursor,duty,purpose,org,activity,category,q)
                .slice(rows.stream().filter(r -> q==null || r.get("displayName").toString().contains(q)).toList());
    }

    /**
     * Rich selection is read-only and independent of the existing GET wire representation.
     * Evaluate the exact authorized roster, then bounded identity/eligibility windows in stable ID order.
     */
    public Map<String, Object> searchPersons(long actor, JsonNode body) {
        var query = ParticipationPersonSearch.decode(body);
        String duty = query.duty(), purpose = query.purpose(), org = query.organization(), category = query.category();
        if ("ATTENDANCE".equals(purpose) && !("VOLUNTEER_COORDINATE".equals(duty) && "VOLUNTEERING".equals(category)
                || "DUTY_COORDINATE".equals(duty) && "DUTY_SERVICE".equals(category))) throw denied();
        people.lock(false);
        var decision = auth.decision(actor);
        require(actor, decision, duty, purpose, org, category);
        try {
            people.requireOrganization(org);
        } catch (ContractProblemException failure) {
            // A retired organization cannot be an active target of this read operation.
            if (failure.getStatus() == HttpStatus.CONFLICT) throw missing();
            throw failure;
        }

        String context = QueryBoundCursor.fingerprint(Arrays.asList("participation-person-search-v1", actor,
                decision.authorizationVersion(), decision.catalogVersion(), duty, purpose, org, category, query.q(),
                query.searchBy(), query.stageIds(), query.cohortIds(), query.admissionYears(), query.personIds(), query.limit()));
        String after = QueryBoundCursor.decode(query.cursor(), context);
        if (after != null && (after.isBlank() || after.length() > 128)) throw QueryBoundCursor.invalid();
        var now = people.now();
        people.verifyDirectoryFacts();
        String studentMatch = null;
        boolean matchResolved = false;
        var matches = new ArrayList<Map<String, Object>>();
        String position = after;
        while (matches.size() <= query.limit()) {
            var window = people.registeredBusinessMemberWindow(org, now, position, query.personIds(), 100);
            if (window.isEmpty()) break;
            position = window.get(window.size() - 1).personId();
            var eligible = eligiblePersons(purpose, org, category,
                    window.stream().map(PersonBusinessScopes.BusinessMember::personId).toList());
            if (eligible.isEmpty()) {
                if (window.size() < 100) break;
                continue;
            }
            if (!matchResolved) {
                if (query.q() != null && "NAME_OR_STUDENT_NUMBER".equals(query.searchBy()))
                    studentMatch = candidates.matchingStudentPerson(query.q());
                matchResolved = true;
            }
            var eligibleIds = Set.copyOf(eligible);
            var facts = candidates.candidates(org, window.stream()
                    .filter(member -> eligibleIds.contains(member.personId())).toList(), now);
            for (String id : eligible) {
                var row = facts.get(id);
                if (row == null || !matches(query, row, studentMatch)) continue;
                var cohort = row.cohortId() == null ? null : wire("cohortId", row.cohortId(), "number", row.cohortNumber());
                matches.add(wire("purpose", purpose, "id", id, "displayName", row.displayName(),
                        "personDetails", wire("stageId", row.stageId(), "cohort", cohort,
                                "admissionYear", row.admissionYear(), "majorClass", row.majorClass())));
                if (matches.size() > query.limit()) break;
            }
            if (window.size() < 100) break;
        }
        boolean more = matches.size() > query.limit();
        var items = more ? matches.subList(0, query.limit()) : matches;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("nextCursor", more ? QueryBoundCursor.encode((String) items.get(items.size() - 1).get("id"), context) : null);
        return result;
    }

    private List<String> eligiblePersons(String purpose, String org, String category, List<String> window) {
        if ("PERSON".equals(purpose)) return window;
        // Windows come exclusively from the strictly verified exact organization's roster.
        var bindings = people.deliveryBindings(window);
        var active = window.stream().filter(id -> {
            var binding = bindings.get(id);
            return binding != null && binding.userId() != null && "ACTIVE".equals(binding.status());
        }).toList();
        if ("ATTENDANCE".equals(purpose) || active.isEmpty()) return active;
        var decisions = authorization.selectedManagementDirectory(active.stream()
                .map(id -> bindings.get(id).userId()).distinct().toList());
        return active.stream().filter(id -> {
            var candidate = decisions.get(bindings.get(id).userId());
            return candidate != null && candidate.accountEligible()
                    && auth.availableScope(candidate, ServiceHoursAuthorization.coordinator(category)).includes(org);
        }).toList();
    }

    private static boolean matches(ParticipationPersonSearch query, BusinessPersonCandidateReader.Candidate row,
                                   String studentMatch) {
        return (query.q() == null || row.displayName().contains(query.q()) || row.personId().equals(studentMatch))
                && (query.stageIds().isEmpty() || row.stageId() != null && query.stageIds().contains(row.stageId()))
                && (query.cohortIds().isEmpty() || row.cohortId() != null && query.cohortIds().contains(row.cohortId()))
                && (query.admissionYears().isEmpty() || row.admissionYear() != null && query.admissionYears().contains(row.admissionYear()));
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
