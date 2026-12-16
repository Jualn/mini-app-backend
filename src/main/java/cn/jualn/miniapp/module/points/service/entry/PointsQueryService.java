package cn.jualn.miniapp.module.points.service.entry;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.*;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.model.ServiceHoursProblems;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import cn.jualn.miniapp.module.points.service.entry.PointsScoring.Result;
import static cn.jualn.miniapp.module.points.service.entry.PointsScoring.wireVersion;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper;
import cn.jualn.miniapp.module.points.mapper.CompetitionMapper;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper.Fact;
import cn.jualn.miniapp.module.points.mapper.PointsLearningMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Plan;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.POINTS_HOURS_REPORT;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.POINTS_CLASSIFICATION_REVIEW;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.checkRange;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PointsQueryService {
    private final PointsPlanService planService;
    private final PointsPlanMapper plans;
    private final PointsEntryMapper entries;
    private final PointsLearningMapper learning;
    private final CompetitionMapper competitions;
    private final ServiceHoursMapper clock;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final PointsScoring scoring;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PlanSummary(String planId, String organizationId, String name, String status, String version, String latestRevisionId) {
        private static PlanSummary from(Plan plan) {
            return new PlanSummary(plan.id(), plan.organization(), plan.name(), plan.status(),
                    Long.toString(plan.version()), plan.latestRevisionId());
        }
    }

    public record PersonalSummary(PlanSummary plan, CreditPeriod period, String personId, LocalDateTime evaluatedAt,
                                  String totalPoints, List<PointsProjectSummary> projects) {}

    public record EntryEvidence(String organizationId, String version, PointsEntrySource source, String title, Integer minutes) {}

    public record EntryDetail(String entryId, String personId, String organizationId, PlanRevision plan, String project,
                              LocalDate creditedOn, CreditPeriod scopePeriod, PointsEntrySource source, String state,
                              String reasonCode, String title, String statusText, String points, Integer minutes,
                              LocalDateTime postedAt, LocalDateTime updatedAt,
                              String version, String previousPoints, String changeReason) {
        public EntryEvidence evidence() {
            return new EntryEvidence(organizationId, version, source, title, minutes);
        }
    }

    private EntryDetail detail(Plan plan, Result result) {
        var row = result.fact();
        var source = result.source();
        boolean timeRule = "AGGREGATE_MINUTES".equals(result.rule().path("kind").asText());
        return new EntryDetail(row.id(), row.personId(), row.organizationId(), new PlanRevision(plan.id(), row.revisionId()),
                row.project(), row.from().equals(row.through()) ? row.from() : null, new CreditPeriod(row.from(), row.through()),
                source, result.state(), result.reason(), row.title(), result.text(),
                result.points() == null || timeRule ? null : result.points().wire(), row.minutes(), row.recognizedAt(),
                row.classifiedAt() != null && row.classifiedAt().isAfter(row.changedAt()) ? row.classifiedAt() : row.changedAt(),
                wireVersion(row), row.previousMinutes() == null || timeRule ? null : PointsValue.service(result.rule(), row.previousMinutes()).wire(),
                row.classificationReason() == null ? row.changeReason() : row.classificationReason());
    }

    public PageResult<PlanSummary> myPlans(long user, int limit, String cursor) {
        String person = authorization.self(user);
        var options = visiblePlans(person).stream().map(PlanSummary::from).toList();
        return page("my-points-plans", user, limit, cursor, person).sliceResult(options);
    }

    public PersonalSummary summary(long user, String planId, LocalDate from, LocalDate through) {
        checkRange(from, through);
        String person = authorization.self(user);
        var plan = ownPlan(person, planId);
        var rows = entries.service(planId, Set.of(person), null, null, from, through);
        var policies = scoring.policies(plan, from, through);
        var score = PointsScoring.score(policies, scoring.combined(policies, rows, Set.of(person), null, from, through),
                new PointsScoring.Selection(null, false));
        return new PersonalSummary(PlanSummary.from(plan), new CreditPeriod(from, through), person, clock.now(),
                score.total(), score.projects());
    }

    public PageResult<EntryDetail> myEntries(long user, String planId, LocalDate from, LocalDate through,
                                       String project, int limit, String cursor) {
        checkRange(from, through);
        if (project != null && !PointsScoring.PROJECTS.contains(project) && !project.matches("CUSTOM_[A-Z0-9_]{1,48}")) throw invalid("project");
        String person = authorization.self(user);
        var plan = ownPlan(person, planId);
        var policies = scoring.policies(plan, from, through);
        var rows = scoring.combined(policies, entries.service(planId, Set.of(person), null, null, from, through), Set.of(person), null, from, through);
        var views = rows.stream().filter(r -> project == null || project.equals(r.fact().project()))
                .map(r -> detail(plan, r)).toList();
        return page("my-points-entries", user, limit, cursor, person, planId, from, through, project).sliceResult(views);
    }

    public EntryDetail myEntry(long user, String planId, String id) {
        String person = authorization.self(user);
        var plan = ownPlan(person, planId);
        var found = entries.service(planId, Set.of(person), null, id, null, null);
        if (found.isEmpty()) {
            var results = learning.facts(planId, Set.of(person), null, id, null, null, null);
            if (results.isEmpty()) {
                var competitionsFound = competitions.entries(planId, Set.of(person), null, id, null, null);
                if (competitionsFound.isEmpty()) throw missing();
                var entry = competitionsFound.get(0);
                return detail(plan, scoring.competitionResult(scoring.policies(plan, entry.occurredOn(), entry.occurredOn()), entry));
            }
            var entry = results.get(0);
            return detail(plan, scoring.learningResult(scoring.policies(plan, entry.scopeFrom(), entry.scopeThrough()),
                    entry, entry.scopeFrom(), entry.scopeThrough()));
        }
        var row = found.get(0);
        var policies = scoring.policies(plan, row.from(), row.through());
        return scoring.resolve(policies, entries.service(planId, Set.of(person), null, null, row.from(), row.through()),
                row.from(), row.through()).stream().filter(r -> id.equals(r.fact().id()))
                .findFirst().map(r -> detail(plan, r)).orElseThrow(ServiceHoursProblems::missing);
    }

    public PageResult<EntryDetail> adminEntries(long actor, String planId, LocalDate from, LocalDate through,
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
        var policies = scoring.policies(plan, from, through);
        boolean all = reporting.includes(plan.organization());
        var rows = all
                ? scoring.combined(policies, entries.service(planId, null, plan.organization(), null, from, through), null, plan.organization(), from, through)
                : scoring.resolve(policies, entries.classificationFacts(planId, plan.organization(), from, through), from, through);
        var views = rows.stream().filter(r -> all || PointsClassification.visible(r.fact(), r.reason()))
                .filter(r -> state == null || state.equals(r.state())).map(r -> detail(plan, r)).toList();
        return page("admin-points-entries", actor, limit, cursor, planId, from, through, state).sliceResult(views);
    }

    record ClassificationEvidence(java.util.function.Function<String, JsonNode> policy,
                                  java.util.function.BiFunction<List<Fact>, String, EntryDetail> result) {}

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    ClassificationEvidence classificationEvidence(Plan plan, LocalDate from, LocalDate through) {
        var policies = scoring.policies(plan, from, through);
        return new ClassificationEvidence(policies::policy, (rows, id) ->
                scoring.resolve(policies, rows, from, through).stream().filter(r -> id.equals(r.fact().id()))
                        .findFirst().map(r -> detail(plan, r)).orElseThrow(ServiceHoursProblems::missing));
    }

    public EntryEvidence appealEntry(String planId, String person, String entryId) {
        var plan = planService.requirePlan(planId, false);
        var service = entries.service(planId, Set.of(person), plan.organization(), entryId, null, null);
        if (!service.isEmpty()) {
            var row = service.get(0);
            return detail(plan, scoring.resolve(scoring.policies(plan,row.from(),row.through()),service,row.from(),row.through()).get(0)).evidence();
        }
        var tasks = learning.facts(planId,Set.of(person),plan.organization(),entryId,null,null,null);
        if (!tasks.isEmpty()) {
            var row = tasks.get(0);
            return detail(plan, scoring.learningResult(scoring.policies(plan,row.scopeFrom(),row.scopeThrough()),row,row.scopeFrom(),row.scopeThrough())).evidence();
        }
        var awards = competitions.entries(planId,Set.of(person),plan.organization(),entryId,null,null);
        if (awards.isEmpty()) throw missing();
        var row = awards.get(0);
        return detail(plan, scoring.competitionResult(scoring.policies(plan,row.occurredOn(),row.occurredOn()),row)).evidence();
    }

    private Plan ownPlan(String person, String plan) {
        return visiblePlans(person).stream().filter(p -> plan.equals(p.id())).findFirst()
                .orElseThrow(ServiceHoursProblems::missing);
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

    public CreditEntry learningEntry(String planId, long assignment) {
        var plan = planService.requirePlan(planId, false);
        var found = learning.facts(planId, null, null, null, assignment, null, null);
        if (found.isEmpty()) throw missing();
        var entry = found.get(0);
        var result = scoring.learningResult(scoring.policies(plan, entry.scopeFrom(), entry.scopeThrough()),
                entry, entry.scopeFrom(), entry.scopeThrough());
        var value = detail(plan, result);
        var source = value.source();
        return new CreditEntry(value.entryId(), value.personId(), value.organizationId(), value.plan(), value.project(),
                value.creditedOn(), value.scopePeriod(),
                new LearningSource(source.kind(), source.taskId(), source.assignmentId(), source.submissionId()),
                value.state(), value.reasonCode(), value.title(), value.statusText(), value.points(), value.minutes(),
                wireTime(value.postedAt()), wireTime(value.updatedAt()), value.version(), value.previousPoints(), value.changeReason());
    }
}
