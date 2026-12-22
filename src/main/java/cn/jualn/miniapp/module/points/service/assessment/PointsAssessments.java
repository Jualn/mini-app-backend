package cn.jualn.miniapp.module.points.service.assessment;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;
import cn.jualn.miniapp.module.points.service.report.PointsReports;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.PointsAssessmentMapper;
import cn.jualn.miniapp.module.points.mapper.PointsAssessmentMapper.Assessment;
import cn.jualn.miniapp.module.points.mapper.PointsAssessmentMapper.Notice;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.PointsReportMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.annotation.JsonInclude;
import cn.jualn.miniapp.module.points.service.entry.PointsProjectSummary;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.model.PointsPage.page;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class PointsAssessments {
    private final PointsAssessmentMapper db;
    private final ServiceHoursMapper store;
    private final PointsReportMapper reportMapper;
    private final ServiceHoursAuthorization auth;
    private final PersonBusinessScopes people;
    private final PointsReports reports;
    private final ObjectMapper json;

    public Map<String,Object> read(String raw) {
        try {
            return json.readValue(raw, new TypeReference<Map<String,Object>>() {});
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unreadable points snapshot", failure);
        }
    }

    private JsonNode report(String id) {
        var row = reportMapper.report(id);
        if (row == null || !"ORIGIN_ORGANIZATION".equals(row.recordBasis())) throw missing();
        return json.valueToTree(read(row.specification()));
    }

    private List<Map<String,Object>> roster(String report) {
        return reportMapper.reportRows(report, null, null).stream().map(this::read).toList();
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AssessmentDetail(String assessmentId, String organizationId, String title, String reportId,
                                   String version, String status, Boolean releaseToPerson, String intakeThrough,
                                   String reviewThrough, String noticeId, String updatedAt, List<AssessmentCheck> checks,
                                   List<AssessmentEvent> history) {}
    public record AssessmentCheck(String kind, long count, boolean blocking) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AssessmentEvent(String action, String actorId, String at, String reportId, String version,
                                  String reason, String noticeId) {}
    public record DatePeriod(String from, String through) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NoticeDetail(String noticeId, String title, String instructions, DatePeriod period, String startsAt,
                               String endsAt, List<String> columns, boolean allowAppeals) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NoticeProject(String project, String points, Number minutes, Number count) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NoticeRow(boolean mine, String displayName, String majorClass, String totalPoints, List<NoticeProject> projects) {}
    public record NoticeRows(NoticeDetail notice, List<NoticeRow> items,
                             @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PersonalResult(String assessmentId, String title, DatePeriod period, String reportId, String confirmedAt,
                                 String totalPoints, List<PointsProjectSummary> projects, String replacesReportId) {}

    public PageResult<AssessmentDetail> list(long actor, String org, String status, int limit, String cursor) {
        auth.read(actor, POINTS_ASSESSMENT_MANAGE, POINTS_NOTICE_PUBLISH).require(org);
        var now = store.now();
        var rows = db.assessments(org).stream().map(row -> view(row, now))
                .filter(row -> status == null || status.equals(row.get("status")))
                .map(row -> json.convertValue(row, AssessmentDetail.class)).toList();
        return page("assessments", actor, limit, cursor, org, status).sliceResult(rows);
    }

    public AssessmentDetail get(long actor, String id) {
        var row = db.assessment(id, false);
        if (row == null) throw missing();
        auth.read(actor, POINTS_ASSESSMENT_MANAGE, POINTS_NOTICE_PUBLISH).require(row.organization());
        return json.convertValue(view(row, store.now()), AssessmentDetail.class);
    }

    private Map<String,Object> view(Assessment row, LocalDateTime now) {
        var value = read(row.representation());
        if ("PUBLISHED".equals(row.status())) {
            var notice = db.notice((String) value.get("noticeId"));
            if (notice == null) throw new IllegalStateException("Missing publication");
            if (!now.isBefore(notice.endsAt())) value.put("status", "REVIEW");
        }
        var metadata = report(row.report());
        var checks = new ArrayList<>(checks(row.id(),metadata));
        if (Set.of("PREPARED","PUBLISHED","REVIEW").contains(row.status())) {
            var current = reports.refresh(0,row.report(),false);
            boolean stale = !metadata.path("scoreDigest").asText().equals(current.get("scoreDigest"));
            checks.add(check("STALE_REPORT", stale ? 1 : 0));
            if (stale && "PREPARED".equals(row.status())) value.put("status","REVIEW");
        }
        value.put("checks", checks);
        return value;
    }

    private List<Map<String,Object>> checks(String id, JsonNode metadata) {
        long identities = metadata.path("identityCount").asLong();
        var report = metadata.path("reportId").asText();
        var org = metadata.at("/criteria/organizationId").asText();
        var plan = metadata.at("/criteria/planId").asText();
        var from = java.time.LocalDate.parse(metadata.at("/criteria/period/from").asText());
        var through = java.time.LocalDate.parse(metadata.at("/criteria/period/through").asText());
        return List.of(check("RECOGNITION",db.recognition(report,org,plan,from,through)),
                check("APPLICATION",db.applications(report,org,plan,from,through)),
                check("CLASSIFICATION", metadata.path("unresolvedCount").asLong() - identities),
                check("IDENTITY",identities),
                check("LEARNING",metadata.path("learningCount").asLong()),
                check("PARTIAL_PERIOD", metadata.path("excludedPartialPeriodCount").asLong()),
                check("APPEAL", db.outstanding(id)));
    }

    private static Map<String,Object> check(String kind, long count) {
        return wire("kind", kind, "count", count, "blocking", count != 0 && !Set.of("PARTIAL_PERIOD","LEARNING","APPLICATION","RECOGNITION").contains(kind));
    }

    public JsonNode create(long actor, String key, JsonNode body) {
        fields(body, "reportId", "title", "releaseToPerson", "intakeThrough", "reviewThrough");
        var decision = auth.begin(actor);
        var report = id(body, "reportId");
        var metadata = report(report);
        var org = metadata.at("/criteria/organizationId").asText();
        auth.requireWrite(decision, org, POINTS_ASSESSMENT_MANAGE);
        if (body.has("releaseToPerson") && !body.get("releaseToPerson").isBoolean()) throw invalid("releaseToPerson");
        var intake = body.has("intakeThrough") ? date(text(body,"intakeThrough",10),"intakeThrough") : null;
        var review = body.has("reviewThrough") ? date(text(body,"reviewThrough",10),"reviewThrough") : null;
        if (intake != null && review != null && intake.isAfter(review)) throw invalid("reviewThrough");
        return PointsCommandReceipts.execute(store, json, actor, "ADMIN", "assessment-create", report, key, body, () -> {
            var id = id();
            var value = wire("assessmentId",id,"organizationId",org,"reportId",report,"title",text(body,"title",200),
                    "status","OPEN","releaseToPerson",body.path("releaseToPerson").asBoolean(false),
                    "intakeThrough",intake,"reviewThrough",review,"history",new ArrayList<>());
            return save(value, actor, 1, "CREATE", null);
        }, true);
    }

    @SuppressWarnings("unchecked")
    private Map<String,Object> save(Map<String,Object> value, long actor, long version, String action, String reason) {
        var now = store.now();
        var id = (String) value.get("assessmentId");
        var report = (String) value.get("reportId");
        value.put("version", Long.toString(version));
        value.put("updatedAt", wireTime(now));
        value.put("checks", checks(id, report(report)));
        ((List<Object>) value.get("history")).add(wire("action",action,"actorId",Long.toString(actor),"at",wireTime(now),
                "reportId",report,"version",Long.toString(version),"reason",reason,"noticeId",value.get("noticeId")));
        var row = new Assessment(id,(String)value.get("organizationId"),report,(String)value.get("status"),version,
                json.valueToTree(value).toString(),now);
        if (version == 1) db.insertAssessment(row);
        else if (db.updateAssessment(row) != 1) throw staleVersion();
        return value;
    }

    public static RuntimeException staleVersion() { return conflict("points-stale-version","版本已经变化，请重新读取"); }
    public static void require(boolean condition) {
        if (!condition) throw conflict("points-state-conflict","当前状态不允许办理该操作");
    }

    public JsonNode decide(long actor, String id, String key, JsonNode body) {
        fields(body, "action", "expectedVersion", "reason", "publication");
        var action = choice(body, "action", Set.of("PREPARE","PUBLISH","WITHDRAW","CONFIRM","ARCHIVE","REOPEN"));
        if ("PUBLISH".equals(action) != body.has("publication")) throw invalid("publication");
        var reason = body.has("reason") || Set.of("REOPEN","WITHDRAW").contains(action) ? text(body,"reason",2000) : null;
        var decision = auth.begin(actor);
        var row = db.assessment(id, true);
        if (row == null) throw missing();
        auth.requireWrite(decision, row.organization(), Set.of("PUBLISH","WITHDRAW").contains(action)
                ? POINTS_NOTICE_PUBLISH : POINTS_ASSESSMENT_MANAGE);
        return PointsCommandReceipts.execute(store, json, actor, "ADMIN", "assessment-decide", id, key, body, () -> {
            if (!Long.toString(row.version()).equals(text(body,"expectedVersion",128))) throw staleVersion();
            var now = store.now();
            var value = view(row, now);
            var status = (String)value.get("status");
            var noticeId = (String)value.get("noticeId");
            switch (action) {
                case "PREPARE" -> {
                    require(Set.of("OPEN","REVIEW").contains(status));
                    var snapshot = reports.refresh(actor, row.report(), true);
                    value.put("reportId", snapshot.get("reportId"));
                    value.remove("noticeId");
                    value.put("status","PREPARED");
                }
                case "PUBLISH" -> {
                    require("PREPARED".equals(status));
                    verify(actor,row);
                    var notice = publish(row, body.path("publication"), now);
                    value.put("noticeId", notice);
                    value.put("status","PUBLISHED");
                }
                case "WITHDRAW" -> {
                    require("PUBLISHED".equals(status));
                    require(db.withdraw(noticeId, now) == 1);
                    value.put("status","REVIEW");
                }
                case "CONFIRM" -> {
                    require("REVIEW".equals(status) && noticeId != null);
                    var notice = db.notice(noticeId);
                    require(notice != null && notice.withdrawnAt() == null && !now.isBefore(notice.endsAt())
                            && notice.report().equals(row.report()));
                    verify(actor,row);
                    value.put("status","CONFIRMED");
                }
                case "ARCHIVE" -> {
                    require("CONFIRMED".equals(status));
                    value.put("status","ARCHIVED");
                }
                case "REOPEN" -> {
                    require(Set.of("CONFIRMED","ARCHIVED").contains(status));
                    value.remove("noticeId");
                    value.put("status","OPEN");
                }
                default -> throw invalid("action");
            }
            return save(value, actor, row.version()+1, action, reason);
        }, true);
    }

    private void verify(long actor, Assessment row) {
        var metadata = report(row.report());
        var current = reports.refresh(actor, row.report(), false);
        if (!metadata.path("scoreDigest").asText().equals(current.get("scoreDigest"))) throw staleVersion();
        current.put("reportId",row.report());
        require(checks(row.id(), json.valueToTree(current)).stream().noneMatch(check -> Boolean.TRUE.equals(check.get("blocking"))));
    }

    private String publish(Assessment row, JsonNode body, LocalDateTime now) {
        fields(body,"reportId","startsAt","endsAt","title","instructions","audience","columns","allowAppeals");
        if (!row.report().equals(id(body,"reportId"))) throw staleVersion();
        var start = instant(body,"startsAt");
        var end = instant(body,"endsAt");
        if (!end.isAfter(start) || !end.isAfter(now)) throw invalid("endsAt");
        text(body,"title",200);
        if (body.has("instructions") && (!body.get("instructions").isTextual() || body.get("instructions").asText().length()>2000))
            throw invalid("instructions");
        choice(body,"audience",Set.of("ORGANIZATION","ROSTER","SELF"));
        if (!body.path("allowAppeals").isBoolean()) throw invalid("allowAppeals");
        var available = report(row.report()).at("/criteria/columns");
        var allowed = new HashSet<>(Set.of("NAME","TOTAL"));
        if (available.isArray()) available.forEach(v -> allowed.add(v.asText()));
        else allowed.addAll(Set.of("MINUTES","COUNT","PROJECT_POINTS"));
        var columns = ids(body,"columns");
        if (!Set.of("NAME","TOTAL","MINUTES","COUNT","PROJECT_POINTS","MAJOR_CLASS").containsAll(columns)
                || !allowed.containsAll(columns)) throw invalid("columns");
        var id = id();
        db.publish(new Notice(id,row.id(),row.report(),start,end,null,body.toString()));
        return id;
    }

    public boolean visible(Notice notice, String person, LocalDateTime now, boolean appealing) {
        if (notice == null || notice.withdrawnAt() != null || now.isBefore(notice.startsAt()) || !now.isBefore(notice.endsAt()))
            return false;
        var batch = db.assessment(notice.assessment(), false);
        if (batch == null || !"PUBLISHED".equals(batch.status()) || !notice.id().equals(read(batch.representation()).get("noticeId")))
            return false;
        var org = people.organizationFact(batch.organization());
        if (org == null || !"ACTIVE".equals(org.status()) || people.cycle(person, batch.organization(), now) == null) return false;
        var config = read(notice.publication());
        if (appealing && !Boolean.TRUE.equals(config.get("allowAppeals"))) return false;
        return !appealing && "ORGANIZATION".equals(config.get("audience"))
                || roster(notice.report()).stream().anyMatch(r -> person.equals(r.get("personId")));
    }

    private NoticeDetail noticeView(Notice notice) {
        var data = read(notice.publication());
        var period = report(notice.report()).at("/criteria/period");
        var columns = ((List<?>) data.get("columns")).stream().map(String.class::cast).toList();
        return new NoticeDetail(notice.id(), (String) data.get("title"), (String) data.get("instructions"),
                new DatePeriod(period.path("from").textValue(), period.path("through").textValue()),
                (String) data.get("startsAt"), (String) data.get("endsAt"), columns, Boolean.TRUE.equals(data.get("allowAppeals")));
    }

    public PageResult<NoticeDetail> notices(long user, int limit, String cursor) {
        var person = auth.self(user);
        var now = store.now();
        var rows = db.active(now).stream().filter(n -> visible(n, person, now, false)).map(this::noticeView).toList();
        return page("my-notices",user,limit,cursor,person).sliceResult(rows);
    }

    public NoticeRows rows(long user, String id, int limit, String cursor) {
        var person = auth.self(user);
        var notice = db.notice(id);
        if (!visible(notice, person, store.now(), false)) throw missing();
        var config = read(notice.publication());
        var columns = (List<?>) config.get("columns");
        var items = new ArrayList<NoticeRow>();
        for (var row : roster(notice.report())) {
            boolean mine = person.equals(row.get("personId"));
            if (!mine && "SELF".equals(config.get("audience"))) continue;
            List<NoticeProject> projects = null;
            if (!Collections.disjoint(columns, List.of("MINUTES", "COUNT", "PROJECT_POINTS"))) {
                projects = new ArrayList<>();
                for (var project : (List<?>) row.get("projects")) {
                    var p = (Map<?,?>) project;
                    projects.add(new NoticeProject((String) p.get("project"),
                            columns.contains("PROJECT_POINTS") ? (String) p.get("points") : null,
                            columns.contains("MINUTES") ? (Number) p.get("minutes") : null,
                            columns.contains("COUNT") ? (Number) p.get("count") : null));
                }
            }
            items.add(new NoticeRow(mine, columns.contains("NAME") ? (String) row.get("displayName") : null,
                    columns.contains("MAJOR_CLASS") ? (String) row.get("majorClass") : null,
                    columns.contains("TOTAL") ? (String) row.get("totalPoints") : null, projects));
        }
        var result = page("notice-rows",user,limit,cursor,id,person).sliceResult(items);
        var noticeDetail = noticeView(notice);
        if (!visible(db.notice(id),person,store.now(),false)) throw missing();
        return new NoticeRows(noticeDetail, result.items(), result.nextCursor());
    }

    public PageResult<PersonalResult> results(long user, int limit, String cursor) {
        var person = auth.self(user);
        var rows = new ArrayList<PersonalResult>();
        for (var batch : db.results()) {
            var data = read(batch.representation());
            if (!Boolean.TRUE.equals(data.get("releaseToPerson"))) continue;
            String previous = null;
            for (var event : (List<?>)data.get("history")) {
                if (!(event instanceof Map<?,?> entry) || !"CONFIRM".equals(entry.get("action"))) continue;
                var reportId = (String)entry.get("reportId");
                var mine = roster(reportId).stream().filter(r -> person.equals(r.get("personId"))).findFirst();
                if (mine.isEmpty()) continue;
                var period = report(reportId).at("/criteria/period");
                var projects = json.convertValue(mine.get().get("projects"), new TypeReference<List<PointsProjectSummary>>() {});
                rows.add(new PersonalResult(batch.id(), (String) data.get("title"),
                        new DatePeriod(period.path("from").textValue(), period.path("through").textValue()), reportId,
                        (String) entry.get("at"), (String) mine.get().get("totalPoints"), projects, previous));
                previous = reportId;
            }
        }
        rows.sort(Comparator.comparing((PersonalResult row) -> java.time.Instant.parse(row.confirmedAt())).reversed());
        return page("my-assessments",user,limit,cursor,person).sliceResult(rows);
    }
}
