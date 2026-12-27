package cn.jualn.miniapp.module.points.service.participation;


import java.util.Map;
import java.util.List;
import java.util.HashMap;
import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;
import cn.jualn.miniapp.module.points.service.hours.ServiceSessionArrangement;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Item;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Participant;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;

@Service
@RequiredArgsConstructor
public class ActivityServiceParticipationService implements ActivityServiceParticipation {
    private final ServiceHoursMapper store;
    private final CurrentAuthorization authorization;
    private final ServiceHoursAuthorization scopes;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    @Override
    public void validateCreditRevision(String org, String category, CreditRevisionReference reference) {
        ServiceCreditChanges.validateRevision(store, json, org, category, reference, true);
    }

    @Override
    public void validateCreditDate(CreditSelection credit, LocalDate date) {
        for (var reference : credit.revisions())
            if (store.creditRule(reference.revisionId()).effectiveFrom().isAfter(date)) throw invalid("credit");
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
    public String createItem(String org, String title, long activityId, long actor, String category, CreditSelection credit) {
        var item = new Item(id(), org, category, title, activityId, "ACTIVE", store.now());
        store.insertItem(item, actor);
        store.setCredit(item.id(), ServiceCreditChanges.activityCreditJson(json, credit));
        return item.id();
    }

    @Override
    public String createSession(String itemId, long actor, SessionArrangement arrangement) {
        var session = ServiceSessionArrangement.create(itemId, arrangement);
        store.insertSession(session, actor);
        return session.id();
    }

    @Override
    public boolean validAttendancePeople(String organization,List<String> ids) {
        return cn.jualn.miniapp.module.points.service.hours.ServiceAttendance
                .eligibleHelpers(people,organization,ids,people.now()).size()==ids.size();
    }

    @Override
    public void configureVolunteer(String sessionId, VolunteerWindow window) {
        store.configureVolunteer(sessionId,window.method(),window.starts(),window.ends(),window.location());
        for (var person : window.helpers()) store.addHelper(sessionId,person);
    }

    @Override
    public void lockCalendars(List<String> persons) {
        if (!persons.isEmpty()) store.lockCalendars(persons);
    }

    @Override
    public void replacePlacements(String itemId,long actor,List<Placement> removed,List<Placement> added) {
        if (removed.isEmpty() && added.isEmpty()) return;
        var item = store.item(itemId,true);
        if (item == null || !"ACTIVE".equals(item.status()) || !"VOLUNTEERING".equals(item.category()))
            throw missing();
        for (int at=0;at<removed.size();at+=250) {
            var batch=removed.subList(at,Math.min(at+250,removed.size()));
            if (store.removePlacements(itemId,batch) != batch.size()) throw ContractProblemException.preconditionFailed();
        }
        for (int at=0;at<added.size();at+=250) {
            var batch=added.subList(at,Math.min(at+250,added.size()));
            store.putPlacements(itemId,batch,actor);
            if (store.countPlacements(itemId,batch) != batch.size()) throw ContractProblemException.preconditionFailed();
        }
    }

    @Override
    public List<SessionView> sessionViews(long activityId, boolean selectable) {
        return store.activitySessions(activityId, selectable).stream()
                .map(session -> new SessionView(session.id(), session.title(), session.from().toString(),
                        new AttendanceRule(session.mode(), session.fixedMinutes(), wireTime(session.starts()), wireTime(session.ends())),
                        session.fixedMinutes(), session.selectable()))
                .toList();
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
    public Map<Long, String> assignedSessions(List<Long> registrations) {
        Map<Long, String> sessions = new HashMap<>();
        for (int start = 0; start < registrations.size(); start += 250) {
            var ids = registrations.subList(start, Math.min(start + 250, registrations.size()));
            for (var row : store.assignedRegistrations(ids)) sessions.put(row.registrationId(), row.sessionId());
        }
        return sessions;
    }

    @Override
    public String assigned(long registration) {
        return store.assignedActivityRegistration(registration);
    }

    @Override
    public void release(long registration) {
        if (store.occurredActivityAssignment(registration))
            throw ContractProblemException.conflict("registration-cancellation-closed", "已有出席事实，不能取消报名");
        store.releaseActivityAssignment(registration);
    }
}
