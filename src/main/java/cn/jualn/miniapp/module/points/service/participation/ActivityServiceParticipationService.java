package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.module.points.service.hours.ServiceSessionArrangement;

import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Item;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Participant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProtocol.*;

@Service
@RequiredArgsConstructor
public class ActivityServiceParticipationService implements ActivityServiceParticipation {
    private final ServiceHoursMapper store;
    private final CurrentAuthorization authorization;
    private final ServiceHoursAuthorization scopes;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    @Override
    public void validatePlan(String org, String title, JsonNode plan) {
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
            var arrangement = ServiceSessionArrangement.decode(item.id(),session.path("arrangement"));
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

    @Override
    public String createItem(String org, String title, long activityId, long actor, JsonNode plan) {
        var item = new Item(id(), org, plan.path("category").asText(), title, activityId, "ACTIVE", store.now());
        store.insertItem(item, actor);
        store.setCredit(item.id(), plan.path("credit").toString());
        return item.id();
    }

    @Override
    public String createSession(String itemId, long actor, JsonNode arrangement) {
        var session = ServiceSessionArrangement.decode(itemId, arrangement);
        store.insertSession(session, actor);
        return session.id();
    }

    @Override
    public SessionView sessionView(String sessionId, boolean selectable) {
        var session = store.session(sessionId, false);
        if (session == null || !"ACTIVE".equals(session.status())) return null;
        return new SessionView(session.id(), session.title(), session.from().toString(),
                new AttendanceRule(session.mode(), session.fixedMinutes(), wireTime(session.starts()), wireTime(session.ends())),
                session.fixedMinutes(), selectable && !store.full(session.id()));
    }

    @Override
    public boolean creditEnabled(String itemId) {
        var credit = store.credit(itemId);
        return (credit == null ? null : ServiceCreditChanges.parse(json, credit)).path("enabled").asBoolean();
    }

    @Override
    public void assign(String itemId, String sessionId, String person, long registration, long user) {
        var item = store.item(itemId, true);
        var session = store.session(sessionId, true);
        if (item == null || session == null || !item.id().equals(session.itemId()) || !"ACTIVE".equals(item.status())
                || !"ACTIVE".equals(session.status()) || store.full(session.id()))
            throw ContractProblemException.conflict("registration-state-conflict", "场次已满或已停用");
        if (store.assignedActivityRegistration(registration) != null)
            throw ContractProblemException.conflict("registration-state-conflict", "原安排已有参与事实");
        if (store.participant(session.id(), person) != null) {
            if (store.restoreActivityAssignment(session.id(), person, registration) != 1)
                throw ContractProblemException.conflict("registration-state-conflict", "场次已有参与事实");
        } else {
            store.insertParticipant(new Participant(session.id(), person, people.personName(person), "ACTIVITY_REGISTRATION",
                    registration, "ASSIGNED", null, null, 1, null), user);
        }
    }

    @Override
    public String assigned(long registration) {
        return store.assignedActivityRegistration(registration);
    }

    @Override
    public void release(long registration) {
        store.releaseActivityAssignment(registration);
    }
}
