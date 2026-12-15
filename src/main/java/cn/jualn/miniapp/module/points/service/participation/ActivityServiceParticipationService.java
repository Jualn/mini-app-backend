package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Session;

import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Item;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Participant;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.time.LocalDate;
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
    public List<String> validateCredit(String org, String title, String category, String creditJson) {
        var item = new Item(id(), org, category, title, null, "ACTIVE", store.now());
        var credit = creditJson.isEmpty() ? MissingNode.getInstance() : ServiceCreditChanges.parse(json, creditJson);
        return ServiceCreditChanges.selection(store, json, item, credit, true).stream()
                .map(ServiceHoursMapper.CreditBinding::revisionId).toList();
    }

    @Override
    public void validateCreditDate(List<String> revisionIds, LocalDate date) {
        for (var revisionId : revisionIds)
            if (store.creditRule(revisionId).effectiveFrom().isAfter(date)) throw invalid("credit");
    }

    @Override
    public void validateResponsible(String org, String category, String person) {
        if (people.cycle(person, org, people.now()) == null) throw missing();
        var binding = people.deliveryBinding(person);
        if (binding == null || binding.userId() == null) throw missing();
        if (!"ACTIVE".equals(binding.status())) throw missing();
        scopes.scope(authorization.current(binding.userId()), ServiceHoursAuthorization.coordinator(category)).require(org);
    }

    @Override
    public String createItem(String org, String title, long activityId, long actor, String category, String creditJson) {
        var item = new Item(id(), org, category, title, activityId, "ACTIVE", store.now());
        store.insertItem(item, actor);
        store.setCredit(item.id(), creditJson);
        return item.id();
    }

    @Override
    public String createSession(String itemId, long actor, SessionArrangement arrangement) {
        var session = new Session(id(), itemId, arrangement.title(), arrangement.date(), arrangement.date(), null,
                arrangement.mode(), arrangement.fixedMinutes(), arrangement.starts(), arrangement.ends(), "ACTIVE");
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
        // Legacy items may have NULL credit, but linked Activity items have explicit credit before their binding is saved.
        var configuration = credit == null ? MissingNode.getInstance() : ServiceCreditChanges.parse(json, credit);
        var enabled = configuration.path("enabled");
        if (!enabled.isBoolean()) throw ContractProblemException.serviceUnavailable("活动参与事项缺少有效的积分配置");
        return enabled.booleanValue();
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
