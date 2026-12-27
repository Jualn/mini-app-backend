package cn.jualn.miniapp.module.points.service.learning;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.entry.PointsQueryService;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;

import cn.jualn.miniapp.module.points.api.LearningCreditAccounting;
import cn.jualn.miniapp.module.points.mapper.PointsLearningMapper;
import cn.jualn.miniapp.module.points.mapper.PointsLearningMapper.Entry;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Set;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PointsLearningCredits implements LearningCreditAccounting {
    private final PointsPlanService planService;
    private final PointsPlanMapper plans;
    private final PointsLearningMapper store;
    private final ServiceHoursMapper clock;
    private final PointsQueryService queries;

    public OptionsPage options(long actor, String organization, int limit, String cursor) {
        var options = new ArrayList<PlanOption>();
        var today = shanghaiDate(clock.now());
        var pagination = page("learning-points-options", actor, limit, cursor, organization);
        int skip = pagination.offset();
        // Keep the existing eligible-option order and actor/organization-bound cursor, but never
        // read every historical revision or assemble the entire organization for one response.
        for (int offset = 0; ; offset += 100) {
            var batch = plans.currentLearningCandidates(organization, today, offset, 100);
            for (var row : batch) {
                var revision = new PointsPlanMapper.Revision(row.revisionId(), row.planId(), row.effectiveFrom(), row.policy(), row.publishedAt());
                var policy = planService.policy(revision);
                var rules = new ArrayList<LearningPointsRule>();
                for (var rule : policy.path("rules")) {
                    String project = rule.path("project").asText();
                    if (!"LEARNING_TASK".equals(rule.path("source").asText(project))) continue;
                    // These are the two rule kinds allowed for learning facts by the published policy contract.
                    String kind = rule.path("kind").asText();
                    if ("LEARNING_TASK".equals(project) && "APPROVED_TASK".equals(kind)) {
                        rules.add(new LearningPointsRule(project, kind, rule.path("points").textValue(), null));
                    } else if (project.matches("CUSTOM_[A-Z0-9_]{1,48}") && "FIXED_PER_COMPLETION".equals(kind)) {
                        rules.add(new LearningPointsRule(project, kind, rule.path("points").textValue(), rule.path("name").textValue()));
                    }
                }
                if (rules.isEmpty()) continue;
                if (skip > 0) { skip--; continue; }
                options.add(new PlanOption(row.planId(), row.revisionId(), row.organization(), row.planName(),
                        row.effectiveFrom().toString(), rules, effectiveLearningDeadline(policy)));
                if (options.size() == pagination.fetch()) {
                    var result = pagination.fromWindow(options);
                    return new OptionsPage(result.items(), result.nextCursor());
                }
            }
            if (batch.size() < 100) break;
        }
        var result = pagination.fromWindow(options);
        return new OptionsPage(result.items(), result.nextCursor());
    }

    public String validateSelection(String planId, String revisionId) {
        return validateSelection(planId,revisionId,null);
    }

    public String validateSelection(String planId, String revisionId, String project) {
        var plan = planService.requirePlan(planId, true);
        var today = shanghaiDate(clock.now());
        var revisions = plans.effectiveThrough(plan.id(), today);
        if (!"ACTIVE".equals(plan.status()) || revisions.isEmpty() || !revisionId.equals(revisions.get(0).id())
                || learningRule(planService.policy(revisions.get(0)),project) == null)
            throw conflict("points-policy-mismatch", "所选规则不是当前可用的学习任务规则");
        return plan.organization();
    }

    public String historicalOrganization(String planId, String revisionId) {
        return historicalOrganization(planId,revisionId,null);
    }

    public String historicalOrganization(String planId, String revisionId, String project) {
        var plan = planService.requirePlan(planId, false);
        if (learningRule(planService.policy(planService.requireRevision(planId, revisionId)), project) == null)
            throw conflict("points-policy-mismatch", "所选规则未启用学习任务积分");
        return plan.organization();
    }

    @Override
    public RewardSummary rewardSummary(String planId, String revisionId, String project) {
        // Display only the exact saved plan, revision and project, including retired versions.
        String selected = project == null ? "LEARNING_TASK" : project;
        if (!"LEARNING_TASK".equals(selected) && !selected.matches("CUSTOM_[A-Z0-9_]{1,48}")) return null;
        try {
            var plan = plans.plan(planId, false);
            if (plan == null) return null;
            var revision = plans.revision(planId, revisionId);
            if (revision == null) return null;
            var policy = planService.policy(revision);
            var rule = learningRule(policy, selected);
            String expectedKind = "LEARNING_TASK".equals(selected) ? "APPROVED_TASK" : "FIXED_PER_COMPLETION";
            if (rule == null || !expectedKind.equals(rule.path("kind").asText()))
                return null;
            String points = rule.path("points").textValue();
            String deadline = effectiveLearningDeadline(policy);
            if (points == null || !points.matches("(0|[1-9][0-9]*)\\.[0-9]{2}") || deadline == null ||
                    !Set.of("ON_TIME_ONLY", "AUTHORIZED_EXTENSION").contains(deadline)) return null;
            String ruleName = "LEARNING_TASK".equals(selected) ? null : rule.path("name").textValue();
            return new RewardSummary(plan.organization(), plan.name(), ruleName, points, deadline);
        } catch (org.springframework.dao.DataAccessException unavailable) {
            // Optional display must not become a false zero or prevent independent task facts.
            return null;
        }
    }

    public CreditEntry entry(String planId, long assignment) {
        return queries.learningEntry(planId, assignment);
    }

    public void revoke(String planId, long assignment, String reason) {
        store.revoke(planId, assignment, reason, clock.now());
    }

    public void update(CreditUpdate update) {
        boolean eligible = update.eligible();
        var plan = planService.requirePlan(update.planId(), false);
        var revision = planService.requireRevision(update.planId(),update.revisionId());
        var policy = planService.policy(revision);
        var day = update.creditedOn();
        if (update.extended() && "ON_TIME_ONLY".equals(effectiveLearningDeadline(policy))) eligible = false;
        String state = switch (update.review()) {
            case "APPROVED" -> eligible ? "COUNTED" : "NOT_COUNTED";
            case "REJECTED" -> "NOT_COUNTED";
            case "PENDING_REVIEW" -> "PENDING";
            default -> throw new IllegalArgumentException("Unsupported credit fact");
        };
        String reason = switch (update.review()) {
            case "APPROVED" -> eligible ? "COUNTED" : "LATE_NOT_ELIGIBLE";
            case "REJECTED" -> "REJECTED";
            default -> "PENDING_REVIEW";
        };
        String text = switch (reason) {
            case "COUNTED" -> "学习成果已通过";
            case "REJECTED" -> "学习成果未通过";
            case "LATE_NOT_ELIGIBLE" -> "该提交窗口不计分";
            default -> "学习成果待审核";
        };
        if ("COUNTED".equals(state) && day.isBefore(revision.effectiveFrom())) {
            state = "NOT_COUNTED";
            reason = "RULE_NOT_APPLICABLE";
            text = "业务日期或人员资格不符合制度";
        }
        var now = clock.now();
        store.update(new Entry(id(), update.planId(), update.revisionId(), plan.organization(), update.person(), update.task(), update.assignment(), update.submission(), update.from(),
                update.through(), state, reason, text, "COUNTED".equals(state) ? now : null, now, 1, null, null, update.project() == null ? "LEARNING_TASK" : update.project(), update.creditedOn()));
    }

    public CreditProjection projection(String plan, long assignment) {
        var found = store.facts(plan, null, null, null, assignment, null, null);
        if (found.isEmpty()) return new CreditProjection("NOT_COUNTED", "尚未提交学习成果", null, null);
        var view = queries.learningEntry(plan,assignment);
        return new CreditProjection(view.state(),view.statusText(),view.entryId(),view.points());
    }

    /**
     * Historical published revisions can predate explicit policy settings.
     * Their existing accounting allows an otherwise eligible authorized extension;
     * use the same effective rule in display and accounting. New revisions still
     * require explicit settings through PointsPlanRules.
     */
    private static String effectiveLearningDeadline(JsonNode policy) {
        var value = policy.path("settings").path("learningDeadline");
        if (value.isMissingNode()) return "AUTHORIZED_EXTENSION";
        return value.textValue();
    }

    private static JsonNode learningRule(JsonNode policy, String project) {
        for (var rule : policy.path("rules")) {
            var code = rule.path("project").asText();
            if ("LEARNING_TASK".equals(rule.path("source").asText(code))
                    && ("*".equals(project) || code.equals(project == null ? "LEARNING_TASK" : project))) return rule;
        }
        return null;
    }
}
