package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper;
import cn.jualn.miniapp.module.points.mapper.CompetitionMapper;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper.Fact;
import cn.jualn.miniapp.module.points.mapper.PointsLearningMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Plan;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Revision;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursAuthorization.Duty.POINTS_HOURS_REPORT;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursAuthorization.Duty.POINTS_CLASSIFICATION_REVIEW;
import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.*;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PointsQueryService {
    private static final List<String> PROJECTS = List.of("VOLUNTEERING", "DUTY_SERVICE", "LEARNING_TASK",
            "SOCIAL_PRACTICE", "COMPETITION");
    private final PointsPlanService planService;
    private final PointsPlanMapper plans;
    private final PointsEntryMapper entries;
    private final PointsLearningMapper learning;
    private final CompetitionMapper competitions;
    private final ServiceHoursMapper clock;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    public Map<String,Object> myPlans(long user, int limit, String cursor) {
        String person = authorization.self(user);
        var options = visiblePlans(person).stream().map(PointsPlanService::view).toList();
        return page("my-points-plans", user, limit, cursor, person).slice(options);
    }

    public Map<String,Object> summary(long user, String planId, LocalDate from, LocalDate through) {
        checkRange(from, through);
        String person = authorization.self(user);
        var plan = ownPlan(person, planId);
        var rows = entries.service(planId, Set.of(person), null, null, from, through);
        var policies = new Policies(plan, from, through);
        var score = score(policies, combined(policies, rows, Set.of(person), null, from, through));
        return wire("plan", PointsPlanService.view(plan), "period", wire("from", from, "through", through),
                "personId", person, "evaluatedAt", wireTime(clock.now()), "totalPoints", score.total(), "projects", score.projects());
    }

    public Map<String,Object> myEntries(long user, String planId, LocalDate from, LocalDate through,
                                       String project, int limit, String cursor) {
        checkRange(from, through);
        if (project != null && !PROJECTS.contains(project) && !project.matches("CUSTOM_[A-Z0-9_]{1,48}")) throw invalid("project");
        String person = authorization.self(user);
        var plan = ownPlan(person, planId);
        var policies = new Policies(plan, from, through);
        var rows = combined(policies, entries.service(planId, Set.of(person), null, null, from, through), Set.of(person), null, from, through);
        var views = rows.stream().filter(r -> project == null || project.equals(r.fact().project()))
                .map(r -> view(plan, r)).toList();
        return page("my-points-entries", user, limit, cursor, person, planId, from, through, project).slice(views);
    }

    public Map<String,Object> myEntry(long user, String planId, String id) {
        String person = authorization.self(user);
        var plan = ownPlan(person, planId);
        var found = entries.service(planId, Set.of(person), null, id, null, null);
        if (found.isEmpty()) {
            var results = learning.facts(planId, Set.of(person), null, id, null, null, null);
            if (results.isEmpty()) {
                var competitionsFound = competitions.entries(planId, Set.of(person), null, id, null, null);
                if (competitionsFound.isEmpty()) throw missing();
                var entry = competitionsFound.get(0);
                return view(plan, competitionResult(new Policies(plan, entry.occurredOn(), entry.occurredOn()), entry));
            }
            var entry = results.get(0);
            return view(plan, learningResult(new Policies(plan, entry.scopeFrom(), entry.scopeThrough()),
                    entry, entry.scopeFrom(), entry.scopeThrough()));
        }
        var row = found.get(0);
        var policies = new Policies(plan, row.from(), row.through());
        return resolve(policies, entries.service(planId, Set.of(person), null, null, row.from(), row.through()),
                row.from(), row.through()).stream().filter(r -> id.equals(r.fact().id()))
                .findFirst().map(r -> view(plan, r)).orElseThrow(ServiceHoursProtocol::missing);
    }

    public Map<String,Object> adminEntries(long actor, String planId, LocalDate from, LocalDate through,
                                          String state, int limit, String cursor) {
        checkRange(from, through);
        if (state != null && !Set.of("COUNTED", "PENDING", "NOT_COUNTED", "REVOKED").contains(state)) throw invalid("state");
        var decision = authorization.decision(actor);
        var reporting = authorization.availableScope(decision, POINTS_HOURS_REPORT);
        var classification = authorization.availableScope(decision, POINTS_CLASSIFICATION_REVIEW);
        var allowed = reporting.union(classification);
        if (allowed.isEmpty()) throw denied();
        var plan = planService.requirePlan(planId, false);
        allowed.require(plan.organization());
        var policies = new Policies(plan, from, through);
        boolean all = reporting.includes(plan.organization());
        var rows = all
                ? combined(policies, entries.service(planId, null, plan.organization(), null, from, through), null, plan.organization(), from, through)
                : resolve(policies, entries.classificationFacts(planId, plan.organization(), from, through), from, through);
        var views = rows.stream().filter(r -> all || PointsClassification.visible(r.fact(), r.reason()))
                .filter(r -> state == null || state.equals(r.state())).map(r -> view(plan, r)).toList();
        return page("admin-points-entries", actor, limit, cursor, planId, from, through, state).slice(views);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public JsonNode classify(long actor, String entryId, String key, JsonNode body) {
        fields(body, "expectedVersion", "source", "relatedSources", "revision", "project", "reason");
        var decision = authorization.begin(actor);
        var planId = entries.planForEntry(entryId);
        if (planId == null) throw missing();
        var plan = planService.requirePlan(planId, true);
        authorization.requireWrite(decision, plan.organization(), POINTS_CLASSIFICATION_REVIEW);
        return PointsCommandReceipts.execute(clock, json, actor, "ADMIN", "points-classify", entryId, key, body, () -> {
            var row = entries.service(planId, null, plan.organization(), entryId, null, null).stream()
                    .findFirst().orElseThrow(ServiceHoursProtocol::missing);
            authorization.independentActor(actor, row.personId());
            if (row.activityId() == null) throw conflict("points-classification-unresolved", "积分明细没有可验证的同源活动");
            var group = sameActivity(plan, row);
            group.stream().map(Fact::recordId).sorted().forEach(entries::lockRecord);
            group = sameActivity(plan, row);
            row = group.stream().filter(f -> entryId.equals(f.id())).findFirst().orElseThrow(ServiceHoursProtocol::missing);
            if (!wireVersion(row).equals(text(body, "expectedVersion", 128)))
                throw conflict("points-stale-version", "积分明细版本已变化");
            var revision = body.path("revision");
            fields(revision, "planId", "revisionId");
            if (!planId.equals(id(revision, "planId")) || !row.revisionId().equals(id(revision, "revisionId")))
                throw conflict("points-policy-mismatch", "选择的规则版本已经变化");
            var policies = new Policies(plan, row.from(), row.through());
            if (!"EFFECTIVE".equals(row.state()) || !"PENDING".equals(PointsClassification.resolution(policies::policy, row, group)))
                throw conflict("points-classification-unresolved", "积分明细没有待处理的同源冲突");
            var sources = new ArrayList<JsonNode>();
            sources.add(body.path("source"));
            if (body.has("relatedSources")) {
                var related = body.path("relatedSources");
                if (!related.isArray() || related.size() > 25) throw invalid("relatedSources");
                related.forEach(sources::add);
            }
            var verified = new java.util.HashSet<String>();
            for (var source : sources) {
                fields(source, "kind", "recordId", "sessionId");
                var recordId = id(source, "recordId");
                if (!"SERVICE_PARTICIPATION".equals(text(source, "kind", 32)) || !verified.add(recordId)
                        || group.stream().noneMatch(f -> f.recordId().equals(recordId) && f.sessionId().equals(id(source, "sessionId"))))
                    throw conflict("points-classification-unresolved", "关联来源缺少可验证的同源事实");
            }
            if (!row.recordId().equals(sources.get(0).path("recordId").asText()))
                throw conflict("points-classification-unresolved", "首个来源必须对应当前明细");
            String project = choice(body, "project", Set.copyOf(PROJECTS));
            if (group.stream().noneMatch(f -> f.project().equals(project) && "EFFECTIVE".equals(f.state())))
                throw conflict("points-classification-unresolved", "同源事实中没有指定的有效项目");
            entries.classify(id(), planId, row, project, actor, clock.now(), text(body, "reason", 2000), body.toString());
            return resolve(policies, sameActivity(plan, row), row.from(), row.through()).stream()
                    .filter(r -> entryId.equals(r.fact().id())).findFirst().map(r -> view(plan, r))
                    .orElseThrow(ServiceHoursProtocol::missing);
        }, true);
    }

    private List<Fact> sameActivity(Plan plan, Fact row) {
        return entries.service(plan.id(), Set.of(row.personId()), row.organizationId(), null, row.from(), row.through())
                .stream().filter(f -> row.activityId().equals(f.activityId()) && row.from().equals(f.from())
                        && row.through().equals(f.through())).toList();
    }

    Map<String,Object> appealEntry(String planId, String person, String entryId) {
        var plan = planService.requirePlan(planId, false);
        var service = entries.service(planId, Set.of(person), plan.organization(), entryId, null, null);
        if (!service.isEmpty()) {
            var row = service.get(0);
            return view(plan, resolve(new Policies(plan,row.from(),row.through()),service,row.from(),row.through()).get(0));
        }
        var tasks = learning.facts(planId,Set.of(person),plan.organization(),entryId,null,null,null);
        if (!tasks.isEmpty()) {
            var row = tasks.get(0);
            return view(plan, learningResult(new Policies(plan,row.scopeFrom(),row.scopeThrough()),row,row.scopeFrom(),row.scopeThrough()));
        }
        var awards = competitions.entries(planId,Set.of(person),plan.organization(),entryId,null,null);
        if (awards.isEmpty()) throw missing();
        var row = awards.get(0);
        return view(plan, competitionResult(new Policies(plan,row.occurredOn(),row.occurredOn()),row));
    }

    Map<String,Score> reportScores(Plan plan, Set<String> people, String organization, LocalDate from, LocalDate through,
                                   JsonNode criteria) {
        var policies = new Policies(plan, from, through);
        var grouped = entries.service(plan.id(), people, organization, null, from, through).stream()
                .collect(Collectors.groupingBy(Fact::personId));
        var learned = learning.facts(plan.id(), people, organization, null, null, from, through).stream()
                .collect(Collectors.groupingBy(PointsLearningMapper.Entry::personId));
        var competition = competitions.entries(plan.id(), people, organization, null, from, through).stream()
                .collect(Collectors.groupingBy(CompetitionMapper.Entry::person));
        var result = new HashMap<String,Score>();
        for (String person : people) {
            var rows = new ArrayList<>(resolve(policies, grouped.getOrDefault(person, List.of()), from, through));
            learned.getOrDefault(person, List.of()).forEach(entry -> rows.add(learningResult(policies, entry, from, through)));
            competition.getOrDefault(person, List.of()).forEach(entry -> rows.addAll(competitionPeriod(policies, entry, from, through)));
            rows.removeIf(row -> !PointsReports.includes(criteria,"projects",row.fact().project())
                    || "MEMBERS_DURING_PERIOD".equals(criteria.path("rosterBasis").asText())
                    && !member(row.fact(),plan.organization()));
            result.put(person, score(policies, rows));
        }
        return result;
    }

    void requireHistoricalPolicy(Plan plan, LocalDate from, LocalDate through) {
        boolean applicable = false;
        var policies = new Policies(plan, from, through);
        for (var revision : plans.effectiveThrough(plan.id(), through)) {
            applicable = true;
            if (!"AUTHORIZED_PERSON_HISTORY".equals(policies.policy(revision.id())
                    .path("historyVisibility").asText())) throw denied();
            if (!revision.effectiveFrom().isAfter(from)) break;
        }
        if (!applicable) throw denied();
    }

    private Plan ownPlan(String person, String plan) {
        return visiblePlans(person).stream().filter(p -> plan.equals(p.id())).findFirst()
                .orElseThrow(ServiceHoursProtocol::missing);
    }

    private List<Plan> visiblePlans(String person) {
        var now = clock.now();
        var today = shanghaiDate(now);
        var organizations = Set.copyOf(people.positiveOrganizations(person, now));
        var historical = new java.util.HashSet<>(entries.historicalPlans(person));
        historical.addAll(learning.historicalPlans(person));
        historical.addAll(competitions.historicalPlans(person));
        var visible = new ArrayList<Plan>();
        for (int offset = 0; ; offset += 100) {
            var rows = plans.plans(null, offset, 100);
            for (var plan : rows) {
                if (historical.contains(plan.id()) || organizations.contains(plan.organization())
                        && "ACTIVE".equals(plan.status()) && !plans.effectiveThrough(plan.id(), today).isEmpty()) visible.add(plan);
            }
            if (rows.size() < 100) return visible;
        }
    }

    record Result(Fact fact, JsonNode rule, String state, String reason, String text, PointsValue points,
                  Map<String,Object> source) {
        Result(Fact fact, JsonNode rule, String state, String reason, String text, PointsValue points) {
            this(fact, rule, state, reason, text, points,
                    wire("kind", "SERVICE_PARTICIPATION", "recordId", fact.recordId(), "sessionId", fact.sessionId()));
        }
    }

    private List<Result> combined(Policies policies, List<Fact> facts, Set<String> people, String origin,
                                  LocalDate from, LocalDate through) {
        var rows = new ArrayList<>(resolve(policies, facts, from, through));
        for (var entry : learning.facts(policies.plan.id(), people, origin, null, null, from, through))
            rows.add(learningResult(policies, entry, from, through));
        for (var entry : competitions.entries(policies.plan.id(), people, origin, null, from, through))
            rows.addAll(competitionPeriod(policies, entry, from, through));
        rows.sort(java.util.Comparator.comparing((Result r) -> r.fact().from()).reversed().thenComparing(r -> r.fact().id()));
        return rows;
    }

    private List<Result> competitionPeriod(Policies policies, CompetitionMapper.Entry entry, LocalDate from, LocalDate through) {
        var result = competitionResult(policies, entry);
        if (!"UPGRADE_DELTA".equals(policies.policy(entry.revisionId()).path("settings").path("awardPeriod").asText())
                || result.points() == null)
            return entry.occurredOn().isBefore(from) ? List.of() : List.of(result);
        var rule = result.rule();
        var events = new java.util.TreeMap<LocalDate,java.math.BigDecimal>();
        var participation = new java.math.BigDecimal(rule.path("participationPoints").asText());
        events.put(entry.occurredOn(), participation);
        for (var raw : competitions.history(entry.recordId())) {
            JsonNode change;
            try { change = json.readTree(raw); }
            catch (JsonProcessingException e) { throw new IllegalStateException("Unreadable award history", e); }
            if (!change.has("claimId")) {
                events.clear();
                events.put(entry.occurredOn(), participation);
            }
            if ("PARTICIPATION".equals(change.path("award").asText())) continue;
            var day = LocalDate.parse(change.path("awardedOn").asText());
            var points = new java.math.BigDecimal(rule.path(awardField(rule, change.path("award").asText())).asText());
            events.merge(day, points, java.math.BigDecimal::max);
        }
        var best = java.math.BigDecimal.ZERO;
        var contribution = java.math.BigDecimal.ZERO;
        LocalDate first = null, last = null;
        for (var event : events.entrySet()) {
            if (event.getKey().isAfter(through)) break;
            var increment = event.getValue().subtract(best);
            if (!event.getKey().isBefore(from) && (increment.signum() > 0 || event.getKey().equals(entry.occurredOn()))) {
                if (first == null) first = event.getKey();
                last = event.getKey();
                contribution = contribution.add(increment.max(java.math.BigDecimal.ZERO));
            }
            best = best.max(event.getValue());
        }
        if (first == null) return List.of();
        var f = result.fact();
        var fact = new Fact(f.id(), f.revisionId(), f.personId(), f.organizationId(), f.project(), null, null, null,
                f.title(), first, last, f.state(), null, f.version(), f.recognizedAt(), f.changedAt(), f.changeReason(),
                null, null, null, null, null);
        return List.of(new Result(fact, rule, result.state(), result.reason(), result.text(),
                PointsValue.decimal(contribution.setScale(2).toPlainString()), result.source()));
    }

    private Result competitionResult(Policies policies, CompetitionMapper.Entry entry) {
        JsonNode record;
        JsonNode latest;
        try {
            record = json.readTree(entry.recordJson());
            latest = json.readTree(entry.decisionJson());
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unreadable competition points fact", failure);
        }
        var time = java.time.OffsetDateTime.parse(latest.path("recordedAt").asText()).toLocalDateTime();
        var fact = new Fact(entry.id(), entry.revisionId(), entry.person(), entry.organization(), "COMPETITION",
                null, null, null, record.path("edition").path("name").asText(), entry.occurredOn(), entry.occurredOn(),
                record.path("status").asText(), null, entry.version(), time, time, latest.path("reason").asText(), null, null, null, null, null);
        var source = wire("kind", "COMPETITION", "recordId", entry.recordId(), "claimId", entry.claimId());
        var rule = policies.project(entry.revisionId(), "COMPETITION");
        if ("REVOKED".equals(fact.state()))
            return new Result(fact, rule, "REVOKED", "INVALIDATED", "竞赛认定已撤销", null, source);
        String field = awardField(rule, record.path("award").asText());
        return eligible(policies,new Result(fact, rule, "COUNTED", "COUNTED", "竞赛认定已确认",
                PointsValue.decimal(rule.path(field).asText()), source));
    }

    private static String awardField(JsonNode rule, String award) {
        return switch (award) {
            case "PARTICIPATION" -> "participationPoints";
            case "COLLEGE" -> rule.has("collegeAwardPoints") ? "collegeAwardPoints" : "schoolAwardPoints";
            case "SCHOOL" -> "schoolAwardPoints";
            case "PROVINCIAL" -> "provincialAwardPoints";
            case "NATIONAL_OR_ABOVE" -> "nationalAwardPoints";
            default -> throw new IllegalStateException("Invalid competition award");
        };
    }

    Map<String,Object> learningEntry(String planId, long assignment) {
        var plan = planService.requirePlan(planId, false);
        var found = learning.facts(planId, null, null, null, assignment, null, null);
        if (found.isEmpty()) throw missing();
        var entry = found.get(0);
        return view(plan, learningResult(new Policies(plan, entry.scopeFrom(), entry.scopeThrough()),
                entry, entry.scopeFrom(), entry.scopeThrough()));
    }

    private Result learningResult(Policies policies, PointsLearningMapper.Entry entry, LocalDate from, LocalDate through) {
        var fact = new Fact(entry.id(), entry.revisionId(), entry.personId(), entry.organizationId(), entry.project(),
                null, null, null, entry.title(), entry.creditedOn()==null ? entry.scopeFrom() : entry.creditedOn(),
                entry.creditedOn()==null ? entry.scopeThrough() : entry.creditedOn(), entry.state(), null, entry.version(),
                entry.postedAt(), entry.updatedAt(), entry.changeReason(), null, null, null, null, null);
        var source = wire("kind", "LEARNING_TASK", "taskId", Long.toString(entry.taskId()),
                "assignmentId", Long.toString(entry.assignmentId()), "submissionId", Long.toString(entry.submissionId()));
        var rule = policies.project(entry.revisionId(), entry.project());
        if (entry.creditedOn()==null && "COUNTED".equals(entry.state()) && (entry.scopeFrom().isBefore(from) || entry.scopeThrough().isAfter(through)))
            return new Result(fact, rule, "NOT_COUNTED", "OUTSIDE_PERIOD", "任务未完整落在所选期间", null, source);
        var points = "COUNTED".equals(entry.state()) ? PointsValue.decimal(rule.path("points").asText()) : null;
        return eligible(policies,new Result(fact, rule, entry.state(), entry.reasonCode(), entry.statusText(), points, source));
    }

    private boolean member(Fact fact, String org) {
        return clock.memberDuring(fact.personId(),org,start(fact.from().plusDays(1)),start(fact.through()));
    }

    private Result eligible(Policies policies, Result result) {
        var row = result.fact();
        var settings = policies.policy(row.revisionId()).path("settings");
        if (settings.isMissingNode() || !"COUNTED".equals(result.state())) return result;
        var profile = clock.profile(row.personId(),row.organizationId(),row.from());
        var filter = settings.path("population");
        if (PointsReports.unknown(filter,profile))
            return new Result(row,result.rule(),"PENDING","AWAITING_CALCULATION","归属日人员资料待核对",null,result.source());
        if (!member(row,row.organizationId()) || !PointsReports.matches(filter,row.personId(),profile))
            return new Result(row,result.rule(),"NOT_COUNTED","RULE_NOT_APPLICABLE","归属日不满足成员或制度条件",null,result.source());
        return result;
    }

    private List<Result> resolve(Policies policies, List<Fact> rows, LocalDate from, LocalDate through) {
        var activities = PointsClassification.effectiveActivities(rows);
        var results = new ArrayList<Result>();
        for (var row : rows) {
            var rule = policies.project(row.revisionId(), row.project());
            if ("REVOKED".equals(row.state())) {
                results.add(new Result(row, rule, "REVOKED", "INVALIDATED", "认定已撤销", null));
            } else if (row.from().isBefore(from) || row.through().isAfter(through)) {
                results.add(new Result(row, rule, "NOT_COUNTED", "OUTSIDE_PERIOD", "事项未完整落在所选期间", null));
            } else {
                var settings = policies.policy(row.revisionId()).path("settings");
                if (!settings.isMissingNode()) {
                    var eligibility = eligible(policies,new Result(row,rule,"COUNTED","COUNTED","",null));
                    if (!"COUNTED".equals(eligibility.state())) {
                        results.add(eligibility);
                        continue;
                    }
                    var participant = clock.participant(row.sessionId(),row.personId());
                    if (participant == null) throw new IllegalStateException("Missing service participation");
                    if (!ServiceCreditChanges.evidence(rule.path("source").asText(row.project()), settings,
                                    participant.source(),participant.registrationId(),row.activityId())) {
                        results.add(new Result(row,rule,"NOT_COUNTED","RULE_NOT_APPLICABLE","人员资格或参与依据不满足制度要求",null));
                        continue;
                    }
                }
                var resolution = PointsClassification.resolution(policies::policy, row, PointsClassification.activityGroup(activities, row));
                if ("PENDING".equals(resolution)) {
                    results.add(new Result(row, rule, "PENDING", "CLASSIFICATION_REQUIRED", "同一参与事实待核定项目", null));
                } else if ("EXCLUDED".equals(resolution)) {
                    results.add(new Result(row, rule, "NOT_COUNTED", "RULE_NOT_APPLICABLE", "已归入其他计分项目", null));
                } else {
                    var points = PointsValue.service(rule, row.minutes());
                    results.add(new Result(row, rule, "COUNTED", "COUNTED",
                            row.minutes() == null ? "已确认出席" : "已确认 " + row.minutes() + " 分钟", points));
                }
            }
        }
        return results;
    }

    private static Map<String,Object> view(Plan plan, Result result) {
        var row = result.fact();
        boolean timeRule = "AGGREGATE_MINUTES".equals(result.rule().path("kind").asText());
        return wire("entryId", row.id(), "personId", row.personId(), "organizationId", row.organizationId(),
                "plan", wire("planId", plan.id(), "revisionId", row.revisionId()), "project", row.project(),
                "creditedOn", row.from().equals(row.through()) ? row.from() : null,
                "scopePeriod", wire("from", row.from(), "through", row.through()), "source", result.source(),
                "state", result.state(), "reasonCode", result.reason(), "title", row.title(), "statusText", result.text(),
                "points", result.points() == null || timeRule ? null : result.points().wire(), "minutes", row.minutes(),
                "postedAt", wireTime(row.recognizedAt()), "updatedAt", wireTime(row.classifiedAt() != null && row.classifiedAt().isAfter(row.changedAt()) ? row.classifiedAt() : row.changedAt()),
                "version", wireVersion(row),
                "previousPoints", row.previousMinutes() == null || timeRule ? null : PointsValue.service(result.rule(), row.previousMinutes()).wire(),
                "changeReason", row.classificationReason() == null ? row.changeReason() : row.classificationReason());
    }

    private static String wireVersion(Fact fact) {
        return Long.toString(fact.version()) + (fact.classificationId() == null ? "" : "." + fact.classificationId());
    }

    record Score(String total, List<Map<String,Object>> projects, long excluded, long unresolved, long identities, long learning, Set<String> revisions, List<String> sources, List<Map<String,Object>> evidence) {}

    private static Score score(Policies policies, List<Result> rows) {
        var totals = new LinkedHashMap<String,PointsValue>();
        for (String project : PROJECTS) {
            if (policies.projects.contains(project)) totals.put(project, PointsValue.ZERO);
        }
        policies.projects.stream().filter(p -> p.startsWith("CUSTOM_")).sorted().forEach(p -> totals.put(p, PointsValue.ZERO));
        var counts = new HashMap<String,Long>();
        var minutes = new HashMap<String,Long>();
        long excluded = 0;
        for (var row : rows) {
            if ("OUTSIDE_PERIOD".equals(row.reason())) excluded++;
            if (row.points() == null) continue;
            var project = row.fact().project();
            totals.merge(project, row.points(), PointsValue::add);
            counts.merge(project, 1L, Math::addExact);
            if (row.fact().minutes() != null) minutes.merge(project, row.fact().minutes().longValue(), Math::addExact);
        }
        var projects = totals.entrySet().stream().map(e -> wire("project", e.getKey(), "points", e.getValue().wire(),
                "count", java.math.BigInteger.valueOf(counts.getOrDefault(e.getKey(), 0L)),
                "minutes", minutes.containsKey(e.getKey()) ? java.math.BigInteger.valueOf(minutes.get(e.getKey())) : null)).toList();
        var total = totals.values().stream().map(value -> new java.math.BigDecimal(value.wire()))
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        return new Score(total.setScale(2).toPlainString(), projects, excluded,
                rows.stream().filter(r -> "PENDING".equals(r.state()) && !"PENDING_REVIEW".equals(r.reason())).count(),
                rows.stream().filter(r -> "AWAITING_CALCULATION".equals(r.reason())).count(),
                rows.stream().filter(r -> "PENDING_REVIEW".equals(r.reason())).count(),
                rows.stream().map(r -> r.fact().revisionId()).collect(Collectors.toSet()),
                rows.stream().map(r -> hash(r.fact().toString() + "|" + r.state() + "|" + r.reason())).sorted().toList(),
                rows.stream().map(r -> wire("entryId",r.fact().id(),"revisionId",r.fact().revisionId(),
                        "source",r.source(),"version",wireVersion(r.fact()),"summary",r.fact().title(),
                        "recognizedMinutes",r.fact().minutes(),"occurredOn",r.fact().from())).toList());
    }

    private final class Policies {
        private final Plan plan;
        private final Map<String,JsonNode> rows = new HashMap<>();
        private final Set<String> projects = new java.util.HashSet<>();

        Policies(Plan plan, LocalDate from, LocalDate through) {
            this.plan = plan;
            for (var revision : plans.effectiveThrough(plan.id(), through)) {
                var value = read(revision);
                rows.put(revision.id(), value);
                value.path("rules").forEach(rule -> projects.add(rule.path("project").asText()));
                if (!revision.effectiveFrom().isAfter(from)) break;
            }
        }

        JsonNode policy(String revision) {
            return rows.computeIfAbsent(revision, id -> read(planService.requireRevision(plan.id(), id)));
        }

        JsonNode project(String revision, String project) {
            for (var rule : policy(revision).path("rules")) {
                if (project.equals(rule.path("project").asText())) return rule;
            }
            throw new IllegalStateException("Fact has no rule in its published revision");
        }

        private JsonNode read(Revision row) {
            return planService.policy(row);
        }
    }
}
