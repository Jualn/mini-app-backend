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
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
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
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PointsLearningCredits implements LearningCreditAccounting {
    private final PointsPlanService planService;
    private final PointsPlanMapper plans;
    private final PointsLearningMapper store;
    private final ServiceHoursMapper clock;
    private final PointsQueryService queries;
    private final ObjectMapper json;

    public OptionsPage options(long actor, String organization, int limit, String cursor) {
        var options = new ArrayList<PlanOption>();
        var today = shanghaiDate(clock.now());
        for (int offset = 0; ; offset += 100) {
            var page = plans.plans(Set.of(organization), offset, 100);
            for (var plan : page) {
                if (!"ACTIVE".equals(plan.status())) continue;
                var revisions = plans.effectiveThrough(plan.id(), today);
                if (revisions.isEmpty()) continue;
                var revision = revisions.get(0);
                var policy = planService.policy(revision);
                if (learningRule(policy, "*") != null)
                    options.add(new PlanOption(plan.id(), revision.id(), plan.organization(), plan.name(),
                            revision.effectiveFrom().toString(),
                            json.convertValue(policy.get("rules"), new TypeReference<java.util.List<ScoringRule>>() {}),
                            json.convertValue(policy.get("classificationRules"), new TypeReference<java.util.List<ClassificationRule>>() {}),
                            json.convertValue(policy.get("settings"), PolicySettings.class),
                            policy.path("historyVisibility").textValue(), wireTime(revision.publishedAt())));
            }
            if (page.size() < 100) break;
        }
        var pagination = page("learning-points-options", actor, limit, cursor, organization);
        return new OptionsPage(pagination.sliceItems(options), pagination.nextCursor(options.size()));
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
        var settings = planService.policy(revision).path("settings");
        var day = update.creditedOn() == null ? update.from() : update.creditedOn();
        if (update.extended() && "ON_TIME_ONLY".equals(settings.path("learningDeadline").asText())) eligible = false;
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

    private static JsonNode learningRule(JsonNode policy, String project) {
        for (var rule : policy.path("rules")) {
            var code = rule.path("project").asText();
            if ("LEARNING_TASK".equals(rule.path("source").asText(code))
                    && ("*".equals(project) || code.equals(project == null ? "LEARNING_TASK" : project))) return rule;
        }
        return null;
    }
}
