package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.api.ServiceAttendancePolicy;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;
import cn.jualn.miniapp.module.points.model.PointsPersonLabel;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.*;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.numericId;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.stringId;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.*;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.recognizedMinutes;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.RULE;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.CATEGORIES;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceHoursService {
    private static final Duty[] ROSTER_READ = {SERVICE_ROSTER_MANAGE, SERVICE_HOURS_RECOGNIZE};
    private static final Set<String> ASSIGNMENT_SOURCES = Set.of("PERSON_SELECTION", "ACTIVITY_REGISTRATION");
    private final ServiceHoursMapper store;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ActivityServiceAttendanceAccess activities;
    private final ObjectMapper json;

    static Duty[] matching(Duty[] duties, String category) {
        if (category == null) return duties;
        var allowed = java.util.Arrays.copyOf(duties,duties.length+1);
        allowed[duties.length] = ServiceHoursAuthorization.coordinator(category);
        return allowed;
    }

    public Map<String,Object> participants(long actor, String sessionId, int limit, String cursor) {
        return participants(actor,sessionId,limit,cursor,null);
    }

    public Map<String,Object> participants(long actor, String sessionId, int limit, String cursor,String filter) {
        if (filter!=null && !Set.of("PENDING","EXCEPTION").contains(filter)) throw invalid("filter");
        var context = context(sessionId);
        authorization.read(actor, matching(ROSTER_READ,context.item().category())).require(context.item().organization());
        var page = filter==null ? page("service-participants",actor,limit,cursor,sessionId)
                : page("service-participants",actor,limit,cursor,sessionId,filter);
        var now = store.now();
        boolean exceptions="EXCEPTION".equals(filter);
        if (exceptions && !canHaveAttendanceIssue(context.session(),now)) return page.result(List.of());
        var rows = filter==null ? store.participants(sessionId, page.offset(), page.fetch())
                : store.filteredParticipants(sessionId,page.offset(),page.fetch(),exceptions,now);
        // Only the already authorized managed-duty roster may disclose current class hints.
        // The lookahead row is pagination evidence, not a requested person's information.
        Map<String,String> identityHints = Map.of();
        if (!rows.isEmpty() && "DUTY_SERVICE".equals(context.item().category())
                && "DUTY_PLAN".equals(context.session().rosterSource())) {
            var ids = rows.stream().limit(page.limit()).map(Participant::personId).toList();
            identityHints = people.currentMemberIdentityHints(context.item().organization(), ids, now);
        }
        var result = new ArrayList<Map<String,Object>>();
        for (var row : rows) {
            var representation = view(context.session(), row, now);
            var hint = identityHints.get(row.personId());
            if (hint != null) representation.put("identityHint", hint);
            result.add(representation);
        }
        return page.result(result);
    }

    public PageResult<PointsPersonLabel> personOptions(long actor, String sessionId, String organization, String stage, String q,
                                            int limit, String cursor) {
        var context = context(sessionId);
        authorization.read(actor, matching(ROSTER_READ,context.item().category())).require(context.item().organization());
        people.lock(false);
        var now = people.now();
        String owner = context.item().organization();
        var session = context.session();
        var source = "MANUAL".equals(session.mode())
                ? people.historicalMembers(owner, start(session.from()),
                        start(session.through().plusDays(1)))
                : people.registeredRoster(owner, now).stream().map(member -> member.personId()).distinct().sorted().toList();
        var candidates = people.filterRoster(source, owner.equals(organization) ? null : organization,
                stage == null ? Set.of() : Set.of(stage), now);
        var names = people.personNames(candidates);
        var labels = candidates.stream()
                .map(person -> new PointsPersonLabel(person, names.get(person)))
                .filter(person -> q == null || person.displayName().contains(q))
                .toList();
        return page("service-person-options", actor, limit, cursor, sessionId, organization, stage, q).sliceResult(labels);
    }

    public JsonNode addParticipants(long actor, String sessionId, String key, JsonNode body) {
        Decision decision = authorization.begin(actor);
        var context = locked(sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_ROSTER_MANAGE,
                ServiceHoursAuthorization.coordinator(context.item().category()));
        String source = choice(body, "source", Set.of("PERSON_SELECTION", "ACTIVITY_REGISTRATIONS"));
        boolean registrations = "ACTIVITY_REGISTRATIONS".equals(source);
        String field = registrations ? "registrationIds" : "personIds";
        fields(body, "source", field);
        var ids = ids(body, field);
        if (registrations && context.item().activityId() == null) throw state("事项没有关联活动");
        if (registrations && !store.managedActivity(context.item().activityId(),context.item().organization(),context.item().id()))
            activities.requireRegistrationRead(actor);
        return command(actor, "ADMIN", "add-participants", sessionId, key, body, () -> {
            requireStandaloneArrangement(store, context.item());
            ServiceSessionFacts.active(activities, context.item(), context.session());
            if (!"DIRECT".equals(context.session().rosterSource())) throw state("请通过所属活动或值班计划调整名单");
            var mode = store.allocation(context.item().id());
            if (mode != null && (!registrations || !"SOCIAL_PRACTICE".equals(context.item().category()) || !"ASSIGN".equals(mode))) throw state("该活动不允许手工安排");
            var result = new ArrayList<Map<String,Object>>();
            var now = store.now();
            // The item/session lock (and linked Activity lock, when present) serializes roster writes.
            // Read capacity once, then account for only the rows this command successfully inserts.
            // Keep registration attribution and member/current-time checks in original candidate order.
            Long remaining = null;
            boolean capacityRead = false;
            Set<String> existing = null;
            for (String candidate : ids) {
                Long registrationId = registrations ? numericId(candidate) : null;
                String person;
                if (registrations) {
                    long user = activities.submittedUser(context.item().activityId(), registrationId);
                    person = people.trustedBoundPerson(user);
                    if (person == null) throw state("报名账号需要核对可信人员绑定");
                } else {
                    person = candidate;
                    requireMember(person, context.item().organization(), people.now());
                }
                if (!capacityRead) {
                    remaining = store.remainingCapacity(sessionId);
                    capacityRead = true;
                }
                if (remaining != null && remaining <= 0) throw state("场次名额已满");
                // Selection has the whole bounded Person ID list. Registration identities are
                // resolved at their original validation point, so do not pre-resolve those.
                Participant prior = null;
                if (registrations) prior = store.participant(sessionId, person);
                else {
                    if (existing == null) existing = new HashSet<>(store.existingParticipantIds(sessionId, ids));
                    if (!existing.add(person)) prior = participant(sessionId, person);
                }
                String assignedSource = registrations ? "ACTIVITY_REGISTRATION" : source;
                Participant row;
                if (prior != null) {
                    if (!unoccurred(prior, "REMOVED")) throw duplicate();
                    if (store.restoreParticipant(prior, assignedSource, registrationId, actor) != 1) throw stale();
                    row = participant(sessionId, person);
                } else {
                    row = new Participant(sessionId, person, personLabel(person).displayName(), assignedSource,
                            registrationId, "ASSIGNED", null, null, 1, null);
                    store.insertParticipant(row, actor);
                }
                if (remaining != null) remaining--;
                result.add(view(context.session(), row, now));
            }
            return wire("items", result);
        });
    }

    public JsonNode removeParticipant(long actor, String sessionId, String personId, String key, JsonNode body) {
        fields(body, "expectedVersion");
        Decision decision = authorization.begin(actor);
        var context = locked(sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_ROSTER_MANAGE,
                ServiceHoursAuthorization.coordinator(context.item().category()));
        return command(actor, "ADMIN", "remove-participant", sessionId + "/" + personId, key, body, () -> {
            requireStandaloneArrangement(store, context.item());
            var row = participant(sessionId, personId);
            version(body, row.version());
            if (!"DIRECT".equals(context.session().rosterSource())) throw state("请通过所属活动或值班计划调整名单");
            var mode = store.allocation(context.item().id());
            if (mode != null && (!"SOCIAL_PRACTICE".equals(context.item().category()) || !"ASSIGN".equals(mode))) throw state("请通过报名管理取消安排");
            if (!unoccurred(row, "ASSIGNED")) throw state("已产生出席事实的安排不可移除");
            updateParticipation(row, "REMOVED", row.checkIn(), row.checkOut());
            return view(context.session(), participant(sessionId, personId), store.now());
        });
    }

    private static boolean unoccurred(Participant row, String state) {
        return state.equals(row.state()) && row.checkIn() == null && row.checkOut() == null && row.recordId() == null;
    }

    public Map<String,Object> assignments(long user, int limit, String cursor, String schedule) {
        String person = authorization.self(user);
        var now = store.now();
        LocalDate day = null;
        var position = cursor;
        if (schedule != null) {
            if (!Set.of("UPCOMING", "HISTORY").contains(schedule))
                throw ContractProblemException.validation(new ContractProblemException.Violation(
                        "query", "schedule", "INVALID_VALUE", "请选择有效的安排范围"));
            day = shanghaiDate(now);
            if (cursor != null) {
                // Keep the first page's Shanghai business day across midnight; the existing
                // opaque page cursor also binds person, schedule and the date.
                if (cursor.length() <= 11 || cursor.charAt(10) != '.') throw invalidAssignmentCursor();
                try {
                    day = LocalDate.parse(cursor.substring(0, 10));
                } catch (DateTimeParseException ex) {
                    throw invalidAssignmentCursor();
                }
                if (day.getYear() < 1000 || day.isAfter(shanghaiDate(now))) throw invalidAssignmentCursor();
                position = cursor.substring(11);
                if (position.isBlank()) throw invalidAssignmentCursor();
            }
        }
        // Missing schedule keeps both the old ordering and old cursor group.
        var page = schedule == null ? page("service-assignments", user, limit, cursor, person)
                : page("service-assignments", user, limit, position, person, schedule, day);
        var result = page.result(store.assignments(person, schedule, day, page.offset(), page.fetch()).stream()
                .map(row -> assignment(new Context(row.item(), row.session()), row.participant(), now,
                        row.activityAllocation(), row.dutySchedule())).toList());
        if (schedule != null && result.get("nextCursor") != null)
            result.put("nextCursor", day + "." + result.get("nextCursor"));
        return result;
    }

    private static ContractProblemException invalidAssignmentCursor() {
        return ContractProblemException.validation(new ContractProblemException.Violation(
                "query", "cursor", "INVALID_CURSOR", "分页位置已失效，请重新加载"));
    }

    public Map<String,Object> assignment(long user, String sessionId) {
        String person = authorization.self(user);
        var row = assigned(sessionId, person);
        return assignment(context(sessionId), row, store.now());
    }

    public JsonNode check(long user, String sessionId, String key, boolean out) {
        return check(user,sessionId,key,out,null);
    }

    public JsonNode check(long user, String sessionId, String key, boolean out, JsonNode body) {
        if (body != null) fields(body,"token");
        String person = authorization.self(user);
        var context = locked(sessionId);
        var row = assigned(sessionId, person);
        String operation = out ? "check-out" : "check-in";
        var session = context.session();
        if (body != null && !session.qr()) throw invalid("token");
        String token = body == null ? null : text(body,"token",512);
        if (session.qr() && token == null) throw state("请扫描现场二维码");
        var fingerprint = session.qr() ? json.valueToTree(List.of(person,ServiceAttendance.digest(token))) : json.valueToTree(person);
        return command(user, "USER", operation, sessionId, key, fingerprint, () -> {
            var now = store.now();
            if (!session.qr() && (out ? row.checkOut() != null : row.checkIn() != null)) return assignment(context, row, now);
            ServiceSessionFacts.active(activities, context.item(), context.session());
            if (session.qr()) {
                ServiceAttendance.verify(store,authorization,people,session,out,token,now);
                if (out ? row.checkOut()!=null : row.checkIn()!=null) return assignment(context,row,now);
            }
            if (!"ASSIGNED".equals(row.state()) || "MANUAL".equals(session.method()))
                throw state("场次不接受签到签退");
            if (out) {
                if (row.checkIn() == null || !now.isAfter(row.checkIn())
                        || !ServiceAttendancePolicy.accepts(session.method(),session.starts(),session.ends(),true,now))
                    throw state("当前不可签退");
                updateParticipation(row, row.state(), row.checkIn(), now);
            } else {
                if (!session.qr() && !ServiceAttendancePolicy.accepts(session.method(),session.starts(),session.ends(),false,now))
                    throw state("当前不在签到窗口");
                updateParticipation(row, row.state(), now, null);
            }
            return assignment(context, participant(sessionId, person), now);
        });
    }

    public JsonNode recognize(long actor, String sessionId, String key, JsonNode body) {
        fields(body, "decisions", "overdueReason");
        return writeBatch(actor, sessionId, key, body, false);
    }

    public JsonNode register(long actor, String sessionId, String key, JsonNode body) {
        fields(body, "records");
        return writeBatch(actor, sessionId, key, body, true);
    }

    private JsonNode writeBatch(long actor, String sessionId, String key, JsonNode body, boolean manual) {
        Decision decision = authorization.begin(actor);
        var context = locked(sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_HOURS_RECOGNIZE,
                ServiceHoursAuthorization.coordinator(context.item().category()));
        var inputs = array(body, manual ? "records" : "decisions");
        return command(actor, "ADMIN", manual ? "register-records" : "recognize-participants", sessionId, key, body, () -> {
            var now = store.now();
            ready(context, now);
            if (manual && (!"MANUAL".equals(context.session().mode()) || !"DIRECT".equals(context.session().rosterSource()))
                    || !manual && "MANUAL".equals(context.session().mode()) && "DIRECT".equals(context.session().rosterSource())) throw state("场次认定方式不匹配");
            // Check the same actual business deadline used by the read model, only for a new
            // command (receipt replay must not change its validation after time has passed).
            String overdueReason = manual ? null : attendanceOverdueReason(context, body, now);
            var result = new ArrayList<Map<String,Object>>();
            var seen = new HashSet<String>();
            Set<String> eligible = null;
            for (var input : inputs) {
                String person = id(input, "personId");
                if (!seen.add(person)) throw invalid("personId");
                authorization.independentActor(actor, person);
                if (manual) {
                    fields(input, "personId", "minutes", "reason");
                    var row = store.participant(sessionId,person);
                    if (row == null) {
                        if (eligible == null) {
                            if (store.allocation(context.item().id()) != null) throw state("活动参与人须先完成报名安排");
                            eligible = new HashSet<>(historicalRoster(context));
                        }
                        if (!eligible.contains(person)) throw missing();
                        row = insertManualParticipant(actor, context, person, "MANUAL");
                    } else if (row.recordId()!=null || !"ASSIGNED".equals(row.state())) throw duplicate();
                    verifyRegistration(context.item(),row);
                    result.add(view(recognize(actor, row, "MANUAL", recognizedMinutes(input, "minutes", context.item().category()),
                            text(input, "reason", 2000), now, null, null)));
                } else {
                    var row = participant(sessionId, person);
                    version(input, row.version());
                    if (row.recordId() != null) throw duplicate();
                    if (!"ASSIGNED".equals(row.state())) throw state("当前参与状态不可认定");
                    if (!"ABSENT".equals(input.path("outcome").asText())) verifyRegistration(context.item(),row);
                    decideAttendance(actor, context, row, input, now, overdueReason);
                    result.add(view(context.session(), participant(sessionId, person), now));
                }
            }
            return wire(manual ? "records" : "items", result);
        });
    }

    private void verifyRegistration(Item item, Participant row) {
        if (row.registrationId()==null) return;
        long user = activities.submittedUser(item.activityId(),row.registrationId());
        if (!row.personId().equals(people.trustedBoundPerson(user))) throw state("报名人员绑定有变，请重新核实");
    }

    private String attendanceOverdueReason(Context context, JsonNode body, LocalDateTime now) {
        var due = ServiceSchedule.recognitionDueOn(context.session().through(),
                ServiceSchedule.recognitionWorkdays(store, json, context.item().id()));
        if (!body.has("overdueReason")) {
            if (shanghaiDate(now).isAfter(due)) {
                throw ContractProblemException.validation(new ContractProblemException.Violation(
                        "body", "/overdueReason", "REQUIRED", "逾期办理时请输入原因"));
            }
            return null;
        }
        // OpenAPI string length is measured in Unicode code points, not UTF-16 units.
        var value = body.path("overdueReason");
        if (!value.isTextual()) throw invalid("overdueReason");
        var reason = value.textValue();
        if (reason.codePointCount(0, reason.length()) > 2000
                || reason.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0xfeff))
            throw invalid("overdueReason");
        return reason;
    }

    private void decideAttendance(long actor, Context context, Participant row, JsonNode input, LocalDateTime now,
                                  String overdueReason) {
        Session session = context.session();
        String outcome = choice(input, "outcome", Set.of("CONFIRM_CANDIDATE", "SET_MINUTES", "CONFIRM_ATTENDANCE", "ABSENT"));
        if ("CONFIRM_ATTENDANCE".equals(outcome)) {
            fields(input, "personId", "expectedVersion", "outcome", "reason");
            if (!"SOCIAL_PRACTICE".equals(context.item().category()) || candidate(session, row) != null)
                throw state("仅无时长证据的社会实践可单独认定出席");
            recognize(actor, row, "PARTICIPATION", null, text(input, "reason", 2000), now, null, null, overdueReason);
            return;
        }
        if ("CONFIRM_CANDIDATE".equals(outcome)) {
            fields(input, "personId", "expectedVersion", "outcome");
            Integer minutes = candidate(session, row);
            if (minutes == null) throw state("该出席记录需要人工核实");
            recognize(actor, row, "PARTICIPATION", minutes, null, now, null, null, overdueReason);
            return;
        }
        if ("SET_MINUTES".equals(outcome)) {
            fields(input, "personId", "expectedVersion", "outcome", "minutes", "reason");
            if (!ServiceRecognition.canSetMinutes(session.rosterSource(),session.mode(),candidate(session,row)))
                throw state("仅异常签到可人工填写时长");
            recognize(actor, row, "PARTICIPATION", positiveInt(input, "minutes"),
                    text(input, "reason", 2000), now, null, null, overdueReason);
            return;
        }
        fields(input, "personId", "expectedVersion", "outcome", "reason");
        store.absence(row, actor, now, text(input, "reason", 2000), overdueReason);
        updateParticipation(row, "ABSENT", row.checkIn(), row.checkOut());
    }

    public JsonNode registerStandalone(long actor, String key, JsonNode body) {
        fields(body, "organizationId", "personId", "category", "title", "date", "minutes", "reason");
        var decision = authorization.begin(actor);
        String organization = id(body, "organizationId");
        authorization.requireWrite(decision, organization, SERVICE_HOURS_RECOGNIZE);
        String person = id(body, "personId");
        authorization.independentActor(actor, person);
        return command(actor, "ADMIN", "register-standalone", "", key, body, () -> {
            var now = store.now();
            var date = date(text(body, "date", 10), "date");
            var context = offline(actor, person, organization, choice(body, "category", CATEGORIES),
                    text(body, "title", 200), date, date, null, now);
            var row = manualParticipant(actor, context, person, "MANUAL");
            var fact = recognize(actor, row, "MANUAL", recognizedMinutes(body, "minutes", context.item().category()), text(body, "reason", 2000),
                    now, null, null);
            return view(fact);
        });
    }

    public JsonNode changeRecord(long actor, String recordId, String key, JsonNode body) {
        Decision decision = authorization.begin(actor);
        var original = record(recordId);
        authorization.requireWrite(decision, original.organization(), SERVICE_RECORD_CORRECT);
        authorization.independentActor(actor, original.personId());
        locked(original.sessionId());
        return command(actor, "ADMIN", "change-record", recordId, key, body, () -> {
            return correctLocked(actor, record(recordId), body);
        });
    }

    public void correctAppeal(long actor, String recordId, String person, String org, JsonNode body) {
        var original = record(recordId);
        if (!org.equals(original.organization()) || !person.equals(original.personId())) throw missing();
        authorization.independentActor(actor, person);
        locked(original.sessionId());
        correctLocked(actor, record(recordId), body);
    }

    private Map<String,Object> correctLocked(long actor, Recognition fact, JsonNode body) {
            String action = choice(body, "action", Set.of("CORRECT", "REVOKE"));
            boolean revoke = "REVOKE".equals(action);
            if (revoke) fields(body, "action", "expectedVersion", "reason");
            else fields(body, "action", "expectedVersion", "minutes", "reason");
            version(body, fact.version());
            return ServiceRecordHistory.history(store, change(actor, fact, action, revoke ? null : recognizedMinutes(body, "minutes", fact.category()),
                    text(body, "reason", 2000), store.now(), null));
    }

    public Context offline(long actor, String person, String organization, String category, String title,
                    LocalDate from, LocalDate through, String ordinal, LocalDateTime now) {
        if (through.isAfter(shanghaiDate(now))) throw state("不能提前认定服务");
        if (store.hasRelatedFact(organization, category, title, from, through, ordinal, person, "")) throw duplicate();
        return createOffline(actor, organization, category, title, from, through, ordinal, now);
    }

    public Context createOffline(long actor, String organization, String category, String title, LocalDate from,
                          LocalDate through, String ordinal, LocalDateTime now) {
        if (through.isAfter(shanghaiDate(now))) throw state("不能提前认定服务");
        var item = new Item(id(), organization, category, title, null, "ACTIVE", now);
        var session = new Session(id(), item.id(), title, from, through, ordinal, "MANUAL", null, null, null, "ACTIVE");
        store.insertItem(item, actor);
        store.insertSession(session, actor);
        return new Context(item, session);
    }

    private List<String> historicalRoster(Context context) {
        return people.historicalMembers(context.item().organization(), start(context.session().from()),
                start(context.session().through().plusDays(1)));
    }

    public Participant manualParticipant(long actor, Context context, String person, String source) {
        if (!historicalRoster(context).contains(person)) throw missing();
        if (store.participant(context.session().id(), person) != null) throw duplicate();
        return insertManualParticipant(actor, context, person, source);
    }

    /** Caller has locked or created the session and established that this participant is absent. */
    public Participant insertManualParticipant(long actor, Context context, String person, String source) {
        requireStandaloneArrangement(store, context.item());
        var row = new Participant(context.session().id(), person, personLabel(person).displayName(), source, null, "ASSIGNED",
                null, null, 1, null);
        store.insertParticipant(row, actor);
        return row;
    }

    public Recognition recognize(long actor, Participant row, String source, Integer minutes, String reason,
                          LocalDateTime now, String proposal, String batch) {
        return recognize(actor, row, source, minutes, reason, now, proposal, batch, null);
    }

    private Recognition recognize(long actor, Participant row, String source, Integer minutes, String reason,
                                  LocalDateTime now, String proposal, String batch, String overdueReason) {
        if (row.recordId() != null) throw duplicate();
        String record = id();
        store.recognize(record, row, source, minutes, RULE, now);
        ServiceCreditChanges.bind(store,json,context(row.sessionId()).item(),record);
        store.revision(record, new Revision(1, "RECOGNIZE", actor, now, minutes, reason, proposal, batch), overdueReason);
        updateParticipation(row, "EFFECTIVE", row.checkIn(), row.checkOut());
        return record(record);
    }

    public Recognition change(long actor, Recognition row, String action, Integer minutes, String reason, LocalDateTime now,
                       String proposal) {
        if (!"EFFECTIVE".equals(row.state())) throw state("记录已经撤销");
        String state = "REVOKE".equals(action) ? "REVOKED" : "EFFECTIVE";
        if (store.changeRecord(row, state, minutes) != 1) throw stale();
        store.revision(row.id(), new Revision(row.version() + 1, action, actor, now, minutes, reason, proposal, null), null);
        var participant = participant(row.sessionId(), row.personId());
        updateParticipation(participant, state, participant.checkIn(), participant.checkOut());
        return record(row.id());
    }

    public Recognition record(String recordId) {
        var record = store.record(recordId);
        if (record == null) throw missing();
        return record;
    }

    public Participant participant(String session, String person) {
        var row = store.participant(session, person);
        if (row == null) throw missing();
        return row;
    }

    private Participant assigned(String session, String person) {
        var row = participant(session, person);
        if (!ASSIGNMENT_SOURCES.contains(row.source()) || "REMOVED".equals(row.state())) throw missing();
        return row;
    }

    private void updateParticipation(Participant row, String state, LocalDateTime in, LocalDateTime out) {
        if (store.changeParticipation(row, state, in, out) != 1) throw stale();
    }

    PointsPersonLabel personLabel(String person) {
        return new PointsPersonLabel(person, people.personName(person));
    }

    private void requireMember(String person, String organization, LocalDateTime at) {
        people.requirePerson(person);
        if (people.cycle(person, organization, at) == null) throw missing();
    }

    public record Context(Item item, Session session) {}

    public Context context(String sessionId) {
        var session = ServiceSessionFacts.session(store, sessionId);
        return new Context(ServiceSessionFacts.item(store, session.itemId(), false), session);
    }

    public Context locked(String sessionId) {
        return ServiceSessionFacts.locked(store, activities, sessionId);
    }

    static void requireStandaloneArrangement(ServiceHoursMapper store, Item item) {
        if ("DUTY_SERVICE".equals(item.category()) && store.managedDutyItem(item.id()))
            throw state("请在值班计划中调整班次或人员");
    }

    public void ready(Context context, LocalDateTime now) {
        ServiceSessionFacts.active(activities, context.item(), context.session());
        if ("VOLUNTEERING".equals(context.item().category()) && !ServiceSessionFacts.volunteerEnded(context.item(), context.session(),
                ServiceSessionFacts.volunteerWindow(activities, context.item(), now), now)) throw state("志愿服务场次尚未结束或结束时间无法确认");
        if (shanghaiDate(now).isBefore(context.session().through())
                || (context.session().ends() != null && now.isBefore(context.session().recognitionAvailableAt())))
            throw state("场次尚未到认定时间");
    }

    public JsonNode command(long actor, String type, String operation, String target, String key, JsonNode body,
                     Supplier<Map<String,Object>> write) {
        return PointsCommandReceipts.execute(store, json, actor, type, operation, target, key, body, write, false);
    }

    public static Map<String,Object> view(Item item) {
        return view(item, null);
    }

    public static Map<String,Object> view(Item item, String allocation) {
        return wire("itemId", item.id(), "organizationId", item.organization(), "category", item.category(),
                "title", item.title(), "activityId", stringId(item.activityId()), "status", item.status(),
                "createdAt", wireTime(item.createdAt()), "activityAllocation", allocation);
    }

    public static Map<String,Object> occurrence(LocalDate from, LocalDate through, String ordinal) {
        return ordinal == null ? wire("kind", "DATE", "date", from.toString())
                : wire("kind", "PERIOD", "period", wire("from", from.toString(), "through", through.toString()),
                        "sourceOrdinal", ordinal);
    }

    public static Map<String,Object> view(Session session) {
        return wire("sessionId", session.id(), "itemId", session.itemId(), "title", session.title(),
                "status", session.status(), "occurrence", occurrence(session.from(), session.through(), session.ordinal()),
                "attendanceMethod",session.method(),"startsAt",wireTime(session.starts()),"endsAt",wireTime(session.ends()),
                "rosterSource",session.rosterSource(),
                "attendanceRule", wire("mode", session.mode(), "minutes", session.fixedMinutes(),
                        "startsAt", "CHECK_IN_OUT".equals(session.mode()) ? wireTime(session.starts()) : null,
                        "endsAt", "CHECK_IN_OUT".equals(session.mode()) ? wireTime(session.ends()) : null));
    }

    public static Integer candidate(Session session, Participant row) {
        if (!"MANUAL".equals(session.method()) && (row.checkIn()==null || session.checksOut() && row.checkOut()==null)) return null;
        if ("FIXED".equals(session.mode())) return session.fixedMinutes();
        if (!"CHECK_IN_OUT".equals(session.mode()) || row.checkIn() == null || row.checkOut() == null) return null;
        LocalDateTime start = row.checkIn().isAfter(session.starts()) ? row.checkIn() : session.starts();
        LocalDateTime end = row.checkOut().isBefore(session.ends()) ? row.checkOut() : session.ends();
        long minutes = Duration.between(start, end).toMinutes();
        return minutes > 0 ? Math.toIntExact(Math.min(minutes, Integer.MAX_VALUE)) : null;
    }

    private static boolean canHaveAttendanceIssue(Session session,LocalDateTime now) {
        return !"MANUAL".equals(session.method()) && session.ends()!=null
                && !now.isBefore(session.recognitionAvailableAt());
    }

    public static String attendanceIssue(Session session, Participant row, LocalDateTime now) {
        if (!canHaveAttendanceIssue(session,now)) return null;
        if (row.checkIn() == null) return "MISSING_CHECK_IN";
        if (row.checkOut() == null && session.checksOut()) return "MISSING_CHECK_OUT";
        return "CHECK_IN_OUT".equals(session.mode()) && candidate(session, row) == null ? "NO_EFFECTIVE_TIME" : null;
    }

    public static Map<String,Object> view(Session session, Participant row, LocalDateTime now) {
        return wire("sessionId", row.sessionId(), "personId", row.personId(), "displayName", row.name(),
                "source", row.source(), "registrationId", stringId(row.registrationId()), "state", row.state(),
                "checkInAt", wireTime(row.checkIn()), "checkOutAt", wireTime(row.checkOut()),
                "candidateMinutes", candidate(session, row), "attendanceIssue", attendanceIssue(session, row, now),
                "recordId", row.recordId(), "version", Long.toString(row.version()));
    }

    public static Map<String,Object> view(Recognition row) {
        return wire("recordId", row.id(), "itemId", row.itemId(), "itemTitle", row.itemTitle(), "sessionId",
                row.sessionId(), "personId", row.personId(), "personDisplayName", row.name(), "organizationId",
                row.organization(), "category", row.category(), "occurrence", occurrence(row.from(), row.through(), row.ordinal()),
                "source", row.source(), "state", row.state(), "version", Long.toString(row.version()), "minutes",
                row.minutes(), "recognizedAt", wireTime(row.recognizedAt()), "ruleVersion", row.ruleVersion());
    }

    private Map<String,Object> assignment(Context context, Participant row, LocalDateTime now) {
        return assignment(context, row, now, store.activityAllocation(context.item().id()),
                "DUTY_PLAN".equals(context.session().rosterSource()) ? store.dutySchedule(context.session().id()) : null);
    }

    private static Map<String,Object> assignment(Context context, Participant row, LocalDateTime now,
                                                 String allocation, DutySchedule duty) {
        var session=view(context.session());
        return wire("item", view(context.item(), allocation), "session", session,
                "participation", view(context.session(), row, now),
                "dutySchedule", duty == null ? null : wire("startsAt", PlatformTime.formatBusinessIso(PlatformTime.fromUtc(duty.starts())),
                        "endsAt", PlatformTime.formatBusinessIso(PlatformTime.fromUtc(duty.ends())), "location", duty.location()));
    }
}
