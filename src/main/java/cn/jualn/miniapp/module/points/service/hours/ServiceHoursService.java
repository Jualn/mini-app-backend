package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import cn.jualn.miniapp.module.activity.service.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.service.hours.ServiceHoursAuthorization.Duty;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceHoursService {
    static final Duty[] ITEM_READ = {SERVICE_ITEM_MANAGE, SERVICE_ROSTER_MANAGE, SERVICE_HOURS_RECOGNIZE,
            SERVICE_RECORD_CORRECT, SERVICE_RECORD_IMPORT};
    static final Duty[] RECORD_READ = {SERVICE_HOURS_RECOGNIZE, SERVICE_RECORD_CORRECT, SERVICE_RECORD_IMPORT,
            SERVICE_HOURS_REPORT};
    private static final Duty[] ROSTER_READ = {SERVICE_ROSTER_MANAGE, SERVICE_HOURS_RECOGNIZE};
    private static final Set<String> ASSIGNMENT_SOURCES = Set.of("PERSON_SELECTION", "ACTIVITY_REGISTRATION");
    private final ServiceHoursMapper store;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ActivityServiceAttendanceAccess activities;
    private final ObjectMapper json;

    public Map<String,Object> items(long actor, String organization, String category, int limit, String cursor) {
        var scope = authorization.read(actor, ITEM_READ);
        var page = page("service-items", actor, limit, cursor, organization, category);
        return page.result(store.items(scope.filter(organization), category(category), page.offset(), page.fetch())
                .stream().map(ServiceHoursService::view).toList());
    }

    public Map<String,Object> item(long actor, String itemId) {
        var scope = authorization.read(actor, ITEM_READ);
        var item = item(itemId, false);
        scope.require(item.organization());
        return view(item);
    }

    public JsonNode createItem(long actor, String key, JsonNode body) {
        fields(body, "organizationId", "category", "title", "activityId");
        String organization = id(body, "organizationId");
        Decision decision = authorization.begin(actor);
        authorization.requireWrite(decision, organization, SERVICE_ITEM_MANAGE);
        String category = choice(body, "category", CATEGORIES);
        String title = text(body, "title", 200);
        Long activity = body.has("activityId") ? numericId(id(body, "activityId")) : null;
        if (activity != null && !"VOLUNTEERING".equals(category)) throw invalid("activityId");
        return command(actor, "ADMIN", "create-item", "", key, body, () -> {
            people.requireOrganization(organization);
            if (activity != null) activities.requireNotCancelled(activity, true);
            var item = new Item(id(), organization, category, title, activity, "ACTIVE", store.now());
            store.insertItem(item, actor);
            return view(item);
        });
    }

    public JsonNode cancelItem(long actor, String itemId, String key) {
        Decision decision = authorization.begin(actor);
        var item = item(itemId, true);
        authorization.requireWrite(decision, item.organization(), SERVICE_ITEM_MANAGE);
        return command(actor, "ADMIN", "cancel-item", itemId, key, null, () -> {
            store.cancelItem(itemId);
            return view(item(itemId, false));
        });
    }

    public Map<String,Object> sessions(long actor, String itemId, int limit, String cursor) {
        var item = item(itemId, false);
        authorization.read(actor, ITEM_READ).require(item.organization());
        var page = page("service-sessions", actor, limit, cursor, itemId);
        return page.result(store.sessions(itemId, page.offset(), page.fetch()).stream().map(ServiceHoursService::view).toList());
    }

    public Map<String,Object> session(long actor, String sessionId) {
        var session = session(sessionId);
        authorization.read(actor, ITEM_READ).require(item(session.itemId(), false).organization());
        return view(session);
    }

    public JsonNode createSession(long actor, String itemId, String key, JsonNode body) {
        fields(body, "title", "date", "attendanceRule");
        Decision decision = authorization.begin(actor);
        var item = item(itemId, true);
        authorization.requireWrite(decision, item.organization(), SERVICE_ITEM_MANAGE);
        String title = text(body, "title", 200);
        LocalDate date = date(text(body, "date", 10), "date");
        var rule = body.path("attendanceRule");
        String mode = choice(rule, "mode", Set.of("MANUAL", "FIXED", "CHECK_IN_OUT"));
        Integer fixed = null;
        LocalDateTime starts = null;
        LocalDateTime ends = null;
        switch (mode) {
            case "FIXED" -> {
                fields(rule, "mode", "minutes");
                fixed = minutes(rule, "minutes");
            }
            case "CHECK_IN_OUT" -> {
                fields(rule, "mode", "startsAt", "endsAt");
                starts = instant(rule, "startsAt");
                ends = instant(rule, "endsAt");
                if (!ends.isAfter(starts) || !shanghaiDate(starts).equals(date)) throw invalid("attendanceRule");
            }
            default -> fields(rule, "mode");
        }
        var session = new Session(id(), itemId, title, date, date, null, mode, fixed, starts, ends, "ACTIVE");
        return command(actor, "ADMIN", "create-session", itemId, key, body, () -> {
            active(item, null);
            store.insertSession(session, actor);
            return view(session);
        });
    }

    public JsonNode cancelSession(long actor, String sessionId, String key) {
        Decision decision = authorization.begin(actor);
        var context = locked(sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_ITEM_MANAGE);
        return command(actor, "ADMIN", "cancel-session", sessionId, key, null, () -> {
            store.cancelSession(sessionId);
            return view(session(sessionId));
        });
    }

    public Map<String,Object> participants(long actor, String sessionId, int limit, String cursor) {
        var context = context(sessionId);
        authorization.read(actor, ROSTER_READ).require(context.item().organization());
        var page = page("service-participants", actor, limit, cursor, sessionId);
        var now = store.now();
        return page.result(store.participants(sessionId, page.offset(), page.fetch()).stream()
                .map(row -> view(context.session(), row, now)).toList());
    }

    public Map<String,Object> personOptions(long actor, String sessionId, String organization, String stage, String q,
                                            int limit, String cursor) {
        var context = context(sessionId);
        authorization.read(actor, ROSTER_READ).require(context.item().organization());
        people.lock(false);
        var now = people.now();
        String owner = context.item().organization();
        var session = context.session();
        var source = "MANUAL".equals(session.mode())
                ? people.historicalMembers(owner, ServiceHoursReports.start(session.from()),
                        ServiceHoursReports.start(session.through().plusDays(1)))
                : people.registeredRoster(owner, now).stream().map(member -> member.personId()).distinct().sorted().toList();
        var candidates = source.stream()
                .filter(person -> organization == null || organization.equals(owner)
                        || people.positiveOrganizations(person, now).contains(organization))
                .filter(person -> stage == null || stage.equals(people.developmentStage(person, now)))
                .map(person -> wire("personId", person, "displayName", personName(person)))
                .filter(person -> q == null || person.get("displayName").toString().contains(q))
                .toList();
        return page("service-person-options", actor, limit, cursor, sessionId, organization, stage, q).slice(candidates);
    }

    public JsonNode addParticipants(long actor, String sessionId, String key, JsonNode body) {
        Decision decision = authorization.begin(actor);
        var context = locked(sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_ROSTER_MANAGE);
        String source = choice(body, "source", Set.of("PERSON_SELECTION", "ACTIVITY_REGISTRATIONS"));
        boolean registrations = "ACTIVITY_REGISTRATIONS".equals(source);
        String field = registrations ? "registrationIds" : "personIds";
        fields(body, "source", field);
        var ids = ids(body, field);
        if (registrations && context.item().activityId() == null) throw state("事项没有关联活动");
        if (registrations) activities.requireRegistrationRead(actor);
        return command(actor, "ADMIN", "add-participants", sessionId, key, body, () -> {
            active(context.item(), context.session());
            var result = new ArrayList<Map<String,Object>>();
            var now = store.now();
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
                if (store.participant(sessionId, person) != null) throw duplicate();
                var row = new Participant(sessionId, person, personName(person),
                        registrations ? "ACTIVITY_REGISTRATION" : source, registrationId, "ASSIGNED",
                        null, null, 1, null);
                store.insertParticipant(row, actor);
                result.add(view(context.session(), row, now));
            }
            return wire("items", result);
        });
    }

    public JsonNode removeParticipant(long actor, String sessionId, String personId, String key, JsonNode body) {
        fields(body, "expectedVersion");
        Decision decision = authorization.begin(actor);
        var context = locked(sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_ROSTER_MANAGE);
        return command(actor, "ADMIN", "remove-participant", sessionId + "/" + personId, key, body, () -> {
            var row = participant(sessionId, personId);
            version(body, row.version());
            if (!"ASSIGNED".equals(row.state()) || row.checkIn() != null) throw state("已产生出席事实的安排不可移除");
            updateParticipation(row, "REMOVED", row.checkIn(), row.checkOut());
            return view(context.session(), participant(sessionId, personId), store.now());
        });
    }

    public Map<String,Object> assignments(long user, int limit, String cursor) {
        String person = authorization.self(user);
        var page = page("service-assignments", user, limit, cursor, person);
        var now = store.now();
        return page.result(store.assignments(person, page.offset(), page.fetch()).stream()
                .map(row -> assignment(context(row.sessionId()), row, now)).toList());
    }

    public Map<String,Object> assignment(long user, String sessionId) {
        String person = authorization.self(user);
        var row = assigned(sessionId, person);
        return assignment(context(sessionId), row, store.now());
    }

    public JsonNode check(long user, String sessionId, String key, boolean out) {
        String person = authorization.self(user);
        var context = locked(sessionId);
        var row = assigned(sessionId, person);
        String operation = out ? "check-out" : "check-in";
        return command(user, "USER", operation, sessionId, key, json.valueToTree(person), () -> {
            var now = store.now();
            if (out ? row.checkOut() != null : row.checkIn() != null) return assignment(context, row, now);
            active(context.item(), context.session());
            if (!"ASSIGNED".equals(row.state()) || !"CHECK_IN_OUT".equals(context.session().mode()))
                throw state("场次不接受签到签退");
            if (out) {
                if (row.checkIn() == null || !now.isAfter(row.checkIn()) || now.isAfter(context.session().ends()))
                    throw state("当前不可签退");
                updateParticipation(row, row.state(), row.checkIn(), now);
            } else {
                if (now.isBefore(context.session().starts()) || !now.isBefore(context.session().ends()))
                    throw state("当前不在签到窗口");
                updateParticipation(row, row.state(), now, null);
            }
            return assignment(context, participant(sessionId, person), now);
        });
    }

    public JsonNode recognize(long actor, String sessionId, String key, JsonNode body) {
        fields(body, "decisions");
        return writeBatch(actor, sessionId, key, body, false);
    }

    public JsonNode register(long actor, String sessionId, String key, JsonNode body) {
        fields(body, "records");
        return writeBatch(actor, sessionId, key, body, true);
    }

    private JsonNode writeBatch(long actor, String sessionId, String key, JsonNode body, boolean manual) {
        Decision decision = authorization.begin(actor);
        var context = locked(sessionId);
        authorization.requireWrite(decision, context.item().organization(), SERVICE_HOURS_RECOGNIZE);
        var inputs = array(body, manual ? "records" : "decisions");
        return command(actor, "ADMIN", manual ? "register-records" : "recognize-participants", sessionId, key, body, () -> {
            var now = store.now();
            ready(context, now);
            if (manual != "MANUAL".equals(context.session().mode())) throw state("场次认定方式不匹配");
            var result = new ArrayList<Map<String,Object>>();
            var seen = new HashSet<String>();
            for (var input : inputs) {
                String person = id(input, "personId");
                if (!seen.add(person)) throw invalid("personId");
                authorization.independentActor(actor, person);
                if (manual) {
                    fields(input, "personId", "minutes", "reason");
                    var row = manualParticipant(actor, context, person, "MANUAL");
                    result.add(view(recognize(actor, row, "MANUAL", minutes(input, "minutes"),
                            text(input, "reason", 2000), now, null, null)));
                } else {
                    var row = participant(sessionId, person);
                    version(input, row.version());
                    if (row.recordId() != null) throw duplicate();
                    if (!"ASSIGNED".equals(row.state())) throw state("当前参与状态不可认定");
                    decideAttendance(actor, context.session(), row, input, now);
                    result.add(view(context.session(), participant(sessionId, person), now));
                }
            }
            return wire(manual ? "records" : "items", result);
        });
    }

    private void decideAttendance(long actor, Session session, Participant row, JsonNode input, LocalDateTime now) {
        String outcome = choice(input, "outcome", Set.of("CONFIRM_CANDIDATE", "SET_MINUTES", "ABSENT"));
        if ("CONFIRM_CANDIDATE".equals(outcome)) {
            fields(input, "personId", "expectedVersion", "outcome");
            Integer minutes = candidate(session, row);
            if (minutes == null) throw state("该出席记录需要人工核实");
            recognize(actor, row, "PARTICIPATION", minutes, null, now, null, null);
            return;
        }
        if ("SET_MINUTES".equals(outcome)) {
            fields(input, "personId", "expectedVersion", "outcome", "minutes", "reason");
            if (!"CHECK_IN_OUT".equals(session.mode()) || candidate(session, row) != null)
                throw state("仅异常签到可人工填写时长");
            recognize(actor, row, "PARTICIPATION", minutes(input, "minutes"),
                    text(input, "reason", 2000), now, null, null);
            return;
        }
        fields(input, "personId", "expectedVersion", "outcome", "reason");
        store.absence(row, actor, now, text(input, "reason", 2000));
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
            var fact = recognize(actor, row, "MANUAL", minutes(body, "minutes"), text(body, "reason", 2000),
                    now, null, null);
            return view(fact);
        });
    }

    public Map<String,Object> recordHistory(long actor, boolean admin, String recordId) {
        var scope = admin ? authorization.read(actor, RECORD_READ) : null;
        String person = admin ? null : authorization.self(actor);
        var row = record(recordId);
        if (admin) scope.require(row.organization());
        else if (!person.equals(row.personId())) throw missing();
        return history(row);
    }

    public JsonNode changeRecord(long actor, String recordId, String key, JsonNode body) {
        Decision decision = authorization.begin(actor);
        var original = record(recordId);
        authorization.requireWrite(decision, original.organization(), SERVICE_RECORD_CORRECT);
        authorization.independentActor(actor, original.personId());
        locked(original.sessionId());
        return command(actor, "ADMIN", "change-record", recordId, key, body, () -> {
            var fact = record(recordId);
            String action = choice(body, "action", Set.of("CORRECT", "REVOKE"));
            boolean revoke = "REVOKE".equals(action);
            if (revoke) fields(body, "action", "expectedVersion", "reason");
            else fields(body, "action", "expectedVersion", "minutes", "reason");
            version(body, fact.version());
            return history(change(actor, fact, action, revoke ? null : minutes(body, "minutes"),
                    text(body, "reason", 2000), store.now(), null));
        });
    }

    public Map<String,Object> records(long actor, boolean admin, String organization, String person, String session,
                                     String category, LocalDate from, LocalDate through, String state,
                                     int limit, String cursor) {
        var filter = recordFilter(actor, admin, organization, person, session, category, from, through, state);
        var page = page("service-records-" + admin, actor, limit, cursor, organization, filter.person(), session,
                category, from, through, state);
        return page.result(store.records(filter, page.offset(), page.fetch()).stream().map(ServiceHoursService::view).toList());
    }

    public byte[] exportRecords(long actor, String organization, String person, String session, String category,
                                LocalDate from, LocalDate through, String state) {
        if (person == null && session == null) throw invalid("personId");
        checkRange(from, through);
        var filter = new RecordFilter(authorization.read(actor, SERVICE_HOURS_REPORT).filter(organization),
                person, session, category(category), from, through, state);
        return ServiceHoursWorkbook.records(store.records(filter, null, null));
    }

    public Map<String,Object> summary(long user, LocalDate from, LocalDate through) {
        String person = authorization.self(user);
        checkRange(from, through);
        var result = metrics(store.records(new RecordFilter(null, person, null, null, from, through, "EFFECTIVE"),
                null, null), from, through);
        return wire("ruleVersion", RULE, "evaluatedAt", wireTime(store.now()), "excludedPartialPeriodCount",
                BigInteger.valueOf(result.excluded()), "metrics", result.metrics());
    }

    static Aggregation metrics(List<Recognition> rows, LocalDate from, LocalDate through) {
        long volunteer = 0;
        long duties = 0;
        long volunteerCount = 0;
        long dutyCount = 0;
        long excluded = 0;
        for (var row : rows) {
            if (!"EFFECTIVE".equals(row.state())) continue;
            if ((from != null && row.from().isBefore(from)) || (through != null && row.through().isAfter(through))) {
                excluded++;
                continue;
            }
            if ("VOLUNTEERING".equals(row.category())) {
                volunteer += row.minutes();
                volunteerCount++;
            } else {
                duties += row.minutes();
                dutyCount++;
            }
        }
        var totalNumerator = BigDecimal.valueOf(volunteer).multiply(BigDecimal.valueOf(3))
                .add(BigDecimal.valueOf(duties).multiply(BigDecimal.valueOf(2)));
        return new Aggregation(excluded, wire("volunteeringMinutes", BigInteger.valueOf(volunteer),
                "volunteeringCount", BigInteger.valueOf(volunteerCount),
                "volunteeringPoints", score(BigDecimal.valueOf(volunteer), 120),
                "dutyMinutes", BigInteger.valueOf(duties), "dutyCount", BigInteger.valueOf(dutyCount),
                "dutyPoints", score(BigDecimal.valueOf(duties), 180),
                "totalPoints", score(totalNumerator, 360)));
    }

    private static String score(BigDecimal numerator, int denominator) {
        return numerator.divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP).toPlainString();
    }

    record Aggregation(long excluded, Map<String,Object> metrics) {}

    Context offline(long actor, String person, String organization, String category, String title,
                    LocalDate from, LocalDate through, String ordinal, LocalDateTime now) {
        if (through.isAfter(shanghaiDate(now))) throw state("不能提前认定服务");
        if (store.hasRelatedFact(organization, category, title, from, through, ordinal, person, "")) throw duplicate();
        return createOffline(actor, organization, category, title, from, through, ordinal, now);
    }

    Context createOffline(long actor, String organization, String category, String title, LocalDate from,
                          LocalDate through, String ordinal, LocalDateTime now) {
        if (through.isAfter(shanghaiDate(now))) throw state("不能提前认定服务");
        var item = new Item(id(), organization, category, title, null, "ACTIVE", now);
        var session = new Session(id(), item.id(), title, from, through, ordinal, "MANUAL", null, null, null, "ACTIVE");
        store.insertItem(item, actor);
        store.insertSession(session, actor);
        return new Context(item, session);
    }

    Participant manualParticipant(long actor, Context context, String person, String source) {
        if (!people.historicalMembers(context.item().organization(), ServiceHoursReports.start(context.session().from()),
                ServiceHoursReports.start(context.session().through().plusDays(1))).contains(person)) throw missing();
        return addManualParticipant(actor, context, person, source);
    }

    Participant addManualParticipant(long actor, Context context, String person, String source) {
        var row = store.participant(context.session().id(), person);
        if (row != null) throw duplicate();
        row = new Participant(context.session().id(), person, personName(person), source, null, "ASSIGNED",
                null, null, 1, null);
        store.insertParticipant(row, actor);
        return row;
    }

    Recognition recognize(long actor, Participant row, String source, int minutes, String reason,
                          LocalDateTime now, String proposal, String batch) {
        if (row.recordId() != null) throw duplicate();
        String record = id();
        store.recognize(record, row, source, minutes, RULE, now);
        store.revision(record, new Revision(1, "RECOGNIZE", actor, now, minutes, reason, proposal, batch));
        updateParticipation(row, "EFFECTIVE", row.checkIn(), row.checkOut());
        return record(record);
    }

    Recognition change(long actor, Recognition row, String action, Integer minutes, String reason, LocalDateTime now,
                       String proposal) {
        if (!"EFFECTIVE".equals(row.state())) throw state("记录已经撤销");
        String state = "REVOKE".equals(action) ? "REVOKED" : "EFFECTIVE";
        if (store.changeRecord(row, state, minutes) != 1) throw stale();
        store.revision(row.id(), new Revision(row.version() + 1, action, actor, now, minutes, reason, proposal, null));
        var participant = participant(row.sessionId(), row.personId());
        updateParticipation(participant, state, participant.checkIn(), participant.checkOut());
        return record(row.id());
    }

    Recognition record(String recordId) {
        var record = store.record(recordId);
        if (record == null) throw missing();
        return record;
    }

    Participant participant(String session, String person) {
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

    String personName(String person) {
        String name = people.personName(person);
        if (name == null) throw missing();
        return name;
    }

    private void requireMember(String person, String organization, LocalDateTime at) {
        people.requirePerson(person);
        if (people.cycle(person, organization, at) == null) throw missing();
    }

    private Item item(String id, boolean lock) {
        var item = store.item(id, lock);
        if (item == null) throw missing();
        return item;
    }

    private Session session(String id) {
        var session = store.session(id, false);
        if (session == null) throw missing();
        return session;
    }

    record Context(Item item, Session session) {}

    Context context(String sessionId) {
        var session = session(sessionId);
        return new Context(item(session.itemId(), false), session);
    }

    Context locked(String sessionId) {
        var snapshot = session(sessionId);
        var parent = item(snapshot.itemId(), true);
        return new Context(parent, store.session(sessionId, true));
    }

    void ready(Context context, LocalDateTime now) {
        active(context.item(), context.session());
        if (shanghaiDate(now).isBefore(context.session().through())
                || (context.session().ends() != null && now.isBefore(context.session().ends())))
            throw state("场次尚未到认定时间");
    }

    private void active(Item item, Session session) {
        if (!"ACTIVE".equals(item.status()) || (session != null && !"ACTIVE".equals(session.status())))
            throw state("服务事项或场次已经取消");
        if (item.activityId() != null) activities.requireNotCancelled(item.activityId(), true);
    }

    private RecordFilter recordFilter(long actor, boolean admin, String organization, String person, String session,
                                      String category, LocalDate from, LocalDate through, String state) {
        checkRange(from, through);
        if (state != null && !Set.of("EFFECTIVE", "REVOKED").contains(state)) throw invalid("state");
        var scopes = admin ? authorization.read(actor, RECORD_READ).filter(organization) : null;
        return new RecordFilter(scopes, admin ? person : authorization.self(actor), session,
                category(category), from, through, state);
    }

    static void checkRange(LocalDate from, LocalDate through) {
        if (from != null && through != null && from.isAfter(through)) throw invalid("through");
    }

    private static String category(String category) {
        if (category != null && !CATEGORIES.contains(category)) throw invalid("category");
        return category;
    }

    JsonNode command(long actor, String type, String operation, String target, String key, JsonNode body,
                     Supplier<Map<String,Object>> write) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,128}")) throw invalid("Idempotency-Key");
        if (target.length() > 128) throw invalid("target");
        String fingerprint = hash(canonical(body).toString());
        Command claim;
        try {
            store.claim(actor, type, operation, target, key, fingerprint);
            claim = store.lockReceipt(actor, type, operation, target, key);
        } catch (org.springframework.dao.PessimisticLockingFailureException failure) {
            throw cn.jualn.miniapp.common.exception.ContractProblemException.conflict("service-operation-in-progress",
                    "同一服务请求仍在处理");
        }
        if (!fingerprint.equals(claim.fingerprint()))
            throw cn.jualn.miniapp.common.exception.ContractProblemException.conflict("service-idempotency-conflict",
                    "同一幂等键已用于不同服务请求");
        if (claim.response() != null) {
            try {
                return json.readTree(claim.response());
            } catch (JsonProcessingException failure) {
                throw new IllegalStateException("Unreadable service receipt", failure);
            }
        }
        JsonNode response = json.valueToTree(write.get());
        store.receipt(actor, type, operation, target, key, response.toString());
        return response;
    }

    static Page page(String resource, long actor, int limit, String cursor, Object... filters) {
        if (limit < 1 || limit > 100) throw invalid("limit");
        String group = resource + "-" + hash(actor + ":" + java.util.Arrays.toString(filters)).substring(0, 16);
        Long decoded = AdminIdCursorCodec.decode(cursor, group);
        if (decoded != null && decoded > Integer.MAX_VALUE - limit) throw invalid("cursor");
        return new Page(group, decoded == null ? 0 : decoded.intValue(), limit);
    }

    record Page(String group, int offset, int limit) {
        int fetch() { return limit + 1; }

        Map<String,Object> slice(List<Map<String,Object>> all) {
            int start = Math.min(offset, all.size());
            return result(all.subList(start, Math.min(start + fetch(), all.size())));
        }

        Map<String,Object> result(List<Map<String,Object>> rows) {
            var result = new LinkedHashMap<String,Object>();
            boolean more = rows.size() > limit;
            result.put("items", more ? rows.subList(0, limit) : rows);
            result.put("nextCursor", more ? AdminIdCursorCodec.encode(group, (long) offset + limit) : null);
            return result;
        }
    }

    static Map<String,Object> view(Item item) {
        return wire("itemId", item.id(), "organizationId", item.organization(), "category", item.category(),
                "title", item.title(), "activityId", stringId(item.activityId()), "status", item.status(),
                "createdAt", wireTime(item.createdAt()));
    }

    static Map<String,Object> occurrence(LocalDate from, LocalDate through, String ordinal) {
        return ordinal == null ? wire("kind", "DATE", "date", from.toString())
                : wire("kind", "PERIOD", "period", wire("from", from.toString(), "through", through.toString()),
                        "sourceOrdinal", ordinal);
    }

    static Map<String,Object> view(Session session) {
        return wire("sessionId", session.id(), "itemId", session.itemId(), "title", session.title(),
                "status", session.status(), "occurrence", occurrence(session.from(), session.through(), session.ordinal()),
                "attendanceRule", wire("mode", session.mode(), "minutes", session.fixedMinutes(),
                        "startsAt", wireTime(session.starts()), "endsAt", wireTime(session.ends())));
    }

    static Integer candidate(Session session, Participant row) {
        if ("FIXED".equals(session.mode())) return session.fixedMinutes();
        if (!"CHECK_IN_OUT".equals(session.mode()) || row.checkIn() == null || row.checkOut() == null) return null;
        LocalDateTime start = row.checkIn().isAfter(session.starts()) ? row.checkIn() : session.starts();
        LocalDateTime end = row.checkOut().isBefore(session.ends()) ? row.checkOut() : session.ends();
        long minutes = Duration.between(start, end).toMinutes();
        return minutes > 0 ? Math.toIntExact(Math.min(minutes, Integer.MAX_VALUE)) : null;
    }

    static String attendanceIssue(Session session, Participant row, LocalDateTime now) {
        if (!"CHECK_IN_OUT".equals(session.mode()) || now.isBefore(session.ends())) return null;
        if (row.checkIn() == null) return "MISSING_CHECK_IN";
        if (row.checkOut() == null) return "MISSING_CHECK_OUT";
        return candidate(session, row) == null ? "NO_EFFECTIVE_TIME" : null;
    }

    static Map<String,Object> view(Session session, Participant row, LocalDateTime now) {
        return wire("sessionId", row.sessionId(), "personId", row.personId(), "displayName", row.name(),
                "source", row.source(), "registrationId", stringId(row.registrationId()), "state", row.state(),
                "checkInAt", wireTime(row.checkIn()), "checkOutAt", wireTime(row.checkOut()),
                "candidateMinutes", candidate(session, row), "attendanceIssue", attendanceIssue(session, row, now),
                "recordId", row.recordId(), "version", Long.toString(row.version()));
    }

    static Map<String,Object> view(Recognition row) {
        return wire("recordId", row.id(), "itemId", row.itemId(), "itemTitle", row.itemTitle(), "sessionId",
                row.sessionId(), "personId", row.personId(), "personDisplayName", row.name(), "organizationId",
                row.organization(), "category", row.category(), "occurrence", occurrence(row.from(), row.through(), row.ordinal()),
                "source", row.source(), "state", row.state(), "version", Long.toString(row.version()), "minutes",
                row.minutes(), "recognizedAt", wireTime(row.recognizedAt()), "ruleVersion", row.ruleVersion());
    }

    Map<String,Object> history(Recognition row) {
        return wire("record", view(row), "revisions", store.revisions(row.id()).stream().map(revision ->
                wire("version", Long.toString(revision.version()), "action", revision.action(), "actorUserId",
                        Long.toString(revision.actor()), "actedAt", wireTime(revision.at()), "minutes", revision.minutes(),
                        "reason", revision.reason(), "proposalId", revision.proposalId(), "importId", revision.importId())).toList());
    }

    private static Map<String,Object> assignment(Context context, Participant row, LocalDateTime now) {
        return wire("item", view(context.item()), "session", view(context.session()),
                "participation", view(context.session(), row, now));
    }
}
