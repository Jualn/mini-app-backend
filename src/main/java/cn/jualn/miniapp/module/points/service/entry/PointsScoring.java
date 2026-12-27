package cn.jualn.miniapp.module.points.service.entry;

import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;

import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import cn.jualn.miniapp.module.points.service.plan.PointsPopulation;
import cn.jualn.miniapp.module.points.service.plan.PointsEligibilityFacts;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.EligibilityKey;

import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper;
import cn.jualn.miniapp.module.points.mapper.CompetitionMapper;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper.Fact;
import cn.jualn.miniapp.module.points.mapper.PointsLearningMapper;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditPeriod;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Plan;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Revision;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonInclude;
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

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.start;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;

/** One evaluator for live entries, personal summaries and frozen report batches.
 * The caller owns authorization, report persistence and the set of people in scope.
 */
@Service
@RequiredArgsConstructor
public class PointsScoring {
    static final List<String> PROJECTS = List.of("VOLUNTEERING", "DUTY_SERVICE", "LEARNING_TASK",
            "SOCIAL_PRACTICE", "COMPETITION");
    private final PointsPlanService planService;
    private final PointsPlanMapper plans;
    private final PointsEntryMapper entries;
    private final PointsLearningMapper learning;
    private final CompetitionMapper competitions;
    private final ServiceHoursMapper clock;
    private final ObjectMapper json;

    public record Selection(Set<String> projects, boolean membersDuringPeriod) {
        public Selection {
            projects = projects == null ? null : Set.copyOf(projects);
        }

        boolean includes(String project) {
            return projects == null || projects.contains(project);
        }
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Map<String,Score> scoreByPerson(Plan plan, Set<String> people, String organization, LocalDate from, LocalDate through,
                                   Selection selection) {
        var policies = new Policies(plan, from, through);
        var service = entries.service(plan.id(), people, organization, null, from, through);
        var lessons = learning.facts(plan.id(), people, organization, null, null, from, through);
        var awards = competitions.entries(plan.id(), people, organization, null, from, through);
        policies.prefetch(service, lessons, awards, from, through);
        var grouped = service.stream().collect(Collectors.groupingBy(Fact::personId));
        var learned = lessons.stream().collect(Collectors.groupingBy(PointsLearningMapper.Entry::personId));
        var competition = awards.stream().collect(Collectors.groupingBy(CompetitionMapper.Entry::person));
        var result = new HashMap<String,Score>();
        for (String person : people) {
            var rows = new ArrayList<>(resolveLoaded(policies, grouped.getOrDefault(person, List.of()), from, through));
            learned.getOrDefault(person, List.of()).forEach(entry -> rows.add(learningResult(policies, entry, from, through)));
            competition.getOrDefault(person, List.of()).forEach(entry -> rows.addAll(competitionPeriod(policies, entry, from, through)));
            rows.removeIf(row -> !selection.includes(row.fact().project())
                    || selection.membersDuringPeriod()
                    && !member(policies, row.fact(), plan.organization()));
            result.put(person, score(policies, rows, selection));
        }
        return result;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void requireHistoricalPolicy(Plan plan, LocalDate from, LocalDate through) {
        var policies = new Policies(plan, from, through);
        if (policies.rows.isEmpty() || policies.rows.values().stream()
                .anyMatch(policy -> !"AUTHORIZED_PERSON_HISTORY".equals(policy.path("historyVisibility").asText()))) {
            throw denied();
        }
    }

    Policies policies(Plan plan, LocalDate from, LocalDate through) {
        return new Policies(plan, from, through);
    }

    record Result(Fact fact, JsonNode rule, String state, String reason, String text, PointsValue points,
                  PointsEntrySource source, CreditPeriod learningPeriod) {
        Result(Fact fact, JsonNode rule, String state, String reason, String text, PointsValue points,
               PointsEntrySource source) {
            this(fact, rule, state, reason, text, points, source, null);
        }

        Result(Fact fact, JsonNode rule, String state, String reason, String text, PointsValue points) {
            this(fact, rule, state, reason, text, points,
                    PointsEntrySource.service(fact.recordId(), fact.sessionId()));
        }
    }

    List<Result> combined(Policies policies, List<Fact> facts, Set<String> people, String origin,
                                  LocalDate from, LocalDate through) {
        var learned = learning.facts(policies.plan.id(), people, origin, null, null, from, through);
        var awards = competitions.entries(policies.plan.id(), people, origin, null, from, through);
        policies.prefetch(facts, learned, awards, from, through);
        var rows = new ArrayList<>(resolveLoaded(policies, facts, from, through));
        for (var entry : learned)
            rows.add(learningResult(policies, entry, from, through));
        for (var entry : awards)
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
        for (var raw : policies.history.getOrDefault(entry.recordId(), List.of())) {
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

    Result competitionResult(Policies policies, CompetitionMapper.Entry entry) {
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
        var source = PointsEntrySource.competition(entry.recordId(), entry.claimId());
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

    static LocalDate learningDay(PointsLearningMapper.Entry entry) {
        if (entry.creditedOn() == null) throw new IllegalStateException("Learning credit missing explicit creditedOn");
        return entry.creditedOn();
    }

    Result learningResult(Policies policies, PointsLearningMapper.Entry entry, LocalDate from, LocalDate through) {
        var day = learningDay(entry);
        var period = new CreditPeriod(entry.scopeFrom(), entry.scopeThrough());
        var fact = new Fact(entry.id(), entry.revisionId(), entry.personId(), entry.organizationId(), entry.project(),
                null, null, null, entry.title(), day, day, entry.state(), null, entry.version(),
                entry.postedAt(), entry.updatedAt(), entry.changeReason(), null, null, null, null, null);
        var source = PointsEntrySource.learning(Long.toString(entry.taskId()), Long.toString(entry.assignmentId()),
                Long.toString(entry.submissionId()));
        var rule = policies.project(entry.revisionId(), entry.project());
        if (day.isBefore(from) || day.isAfter(through))
            return new Result(fact, rule, "NOT_COUNTED", "OUTSIDE_PERIOD", "积分归属日不在所选期间", null, source, period);
        var points = "COUNTED".equals(entry.state()) ? PointsValue.decimal(rule.path("points").asText()) : null;
        var result = eligible(policies, new Result(fact, rule, entry.state(), entry.reasonCode(), entry.statusText(), points, source));
        // Keep the original business period for entry presentation, not eligibility or scoring.
        return new Result(fact, rule, result.state(), result.reason(), result.text(), result.points(), source, period);
    }

    private static EligibilityKey key(Fact fact) {
        return PointsEligibilityFacts.key(fact.personId(), fact.organizationId(), fact.from(), fact.through(), fact.sessionId());
    }

    private boolean member(Policies policies, Fact fact, String org) {
        if (org.equals(fact.organizationId()) && policies.eligibility.loaded(key(fact)))
            return policies.eligibility.get(key(fact)).member();
        return clock.memberDuring(fact.personId(),org,start(fact.from().plusDays(1)),start(fact.through()));
    }

    private Result eligible(Policies policies, Result result) {
        var row = result.fact();
        var settings = policies.policy(row.revisionId()).path("settings");
        if (settings.isMissingNode() || !"COUNTED".equals(result.state())) return result;
        var evidence = policies.eligibility.get(key(row));
        var profile = evidence.profile();
        var filter = settings.path("population");
        if (PointsPopulation.unknown(filter,profile))
            return new Result(row,result.rule(),"PENDING","AWAITING_CALCULATION","归属日人员资料待核对",null,result.source());
        if (!evidence.member() || !PointsPopulation.matches(filter,row.personId(),profile))
            return new Result(row,result.rule(),"NOT_COUNTED","RULE_NOT_APPLICABLE","归属日不满足成员或制度条件",null,result.source());
        return result;
    }

    List<Result> resolve(Policies policies, List<Fact> rows, LocalDate from, LocalDate through) {
        policies.prefetch(rows, List.of(), List.of(), from, through);
        return resolveLoaded(policies, rows, from, through);
    }

    private List<Result> resolveLoaded(Policies policies, List<Fact> rows, LocalDate from, LocalDate through) {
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
                    var participant = policies.eligibility.get(key(row));
                    if (participant.participantId() == null) throw new IllegalStateException("Missing service participation");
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

    static String wireVersion(Fact fact) {
        return Long.toString(fact.version()) + (fact.classificationId() == null ? "" : "." + fact.classificationId());
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ScoreEvidence(String entryId, String revisionId, PointsEntrySource source, String version,
                                String summary, Integer recognizedMinutes, LocalDate occurredOn) {}
    public record Score(String total, List<PointsProjectSummary> projects, long excluded, long unresolved, long identities,
                        long learning, Set<String> revisions, List<String> sources, List<ScoreEvidence> evidence) {}

    static Score score(Policies policies, List<Result> rows, Selection selection) {
        var totals = new LinkedHashMap<String,PointsValue>();
        for (String project : PROJECTS) {
            if (selection.includes(project) && policies.projects.contains(project)) totals.put(project, PointsValue.ZERO);
        }
        policies.projects.stream().filter(p -> p.startsWith("CUSTOM_") && selection.includes(p)).sorted().forEach(p -> totals.put(p, PointsValue.ZERO));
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
        var projects = totals.entrySet().stream().map(e -> new PointsProjectSummary(e.getKey(), null, e.getValue().wire(),
                java.math.BigInteger.valueOf(counts.getOrDefault(e.getKey(), 0L)),
                minutes.containsKey(e.getKey()) ? java.math.BigInteger.valueOf(minutes.get(e.getKey())) : null)).toList();
        var total = totals.values().stream().map(value -> new java.math.BigDecimal(value.wire()))
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        return new Score(total.setScale(2).toPlainString(), projects, excluded,
                rows.stream().filter(r -> "PENDING".equals(r.state()) && !"PENDING_REVIEW".equals(r.reason())).count(),
                rows.stream().filter(r -> "AWAITING_CALCULATION".equals(r.reason())).count(),
                rows.stream().filter(r -> "PENDING_REVIEW".equals(r.reason())).count(),
                rows.stream().map(r -> r.fact().revisionId()).collect(Collectors.toSet()),
                rows.stream().map(r -> hash(r.fact().toString() + "|" + r.state() + "|" + r.reason())).sorted().toList(),
                rows.stream().map(r -> new ScoreEvidence(r.fact().id(), r.fact().revisionId(), r.source(),
                        wireVersion(r.fact()), r.fact().title(), r.fact().minutes(), r.fact().from())).toList());
    }

    final class Policies {
        private final Plan plan;
        private final PointsEligibilityFacts eligibility = new PointsEligibilityFacts(clock);
        private final Map<String, List<String>> history = new HashMap<>();
        private final Map<String,JsonNode> rows = new HashMap<>();
        private final Set<String> projects = new java.util.HashSet<>();

        private void prefetch(List<Fact> service, List<PointsLearningMapper.Entry> lessons,
                              List<CompetitionMapper.Entry> awards, LocalDate from, LocalDate through) {
            var keys = new ArrayList<EligibilityKey>();
            for (var row : service) {
                if (!"REVOKED".equals(row.state()) && !row.from().isBefore(from) && !row.through().isAfter(through)
                        && policy(row.revisionId()).has("settings")) keys.add(key(row));
            }
            for (var row : lessons) {
                if (!"COUNTED".equals(row.state()) || !policy(row.revisionId()).has("settings")) continue;
                var date = learningDay(row);
                if (date.isBefore(from) || date.isAfter(through)) continue;
                keys.add(PointsEligibilityFacts.key(row.personId(), row.organizationId(), date, date, null));
            }
            for (var row : awards) {
                if (policy(row.revisionId()).has("settings"))
                    keys.add(PointsEligibilityFacts.key(row.person(), row.organization(), row.occurredOn(), row.occurredOn(), null));
            }
            eligibility.load(keys);
            var records = awards.stream().filter(row -> "UPGRADE_DELTA".equals(
                            policy(row.revisionId()).path("settings").path("awardPeriod").asText()))
                    .map(CompetitionMapper.Entry::recordId).distinct().filter(id -> !history.containsKey(id)).toList();
            for (int i = 0; i < records.size(); i += 100) {
                var window = records.subList(i, Math.min(i + 100, records.size()));
                for (var event : competitions.histories(window))
                    history.computeIfAbsent(event.recordId(), ignored -> new ArrayList<>()).add(event.representation());
            }
        }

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
