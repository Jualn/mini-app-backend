package cn.jualn.miniapp.module.points.service.plan;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.entry.PointsClassification;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Plan;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Revision;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.text;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.fields;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class PointsPlanService {
    private static final ServiceHoursAuthorization.Duty[] READ = {
            POINTS_POLICY_MANAGE, POINTS_HOURS_REPORT, POINTS_PERSON_HISTORY_REPORT
    };

    private final PointsPlanMapper plans;
    private final PointsEntryMapper entries;
    private final ServiceHoursMapper receipts;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Map<String,Object> list(long actor, String organization, int limit, String cursor) {
        var decision = authorization.decision(actor);
        var read = authorization.availableScope(decision, READ);
        var classification = authorization.availableScope(decision, POINTS_CLASSIFICATION_REVIEW);
        var allowed = read.union(classification);
        if (allowed.isEmpty()) throw denied();

        var page = page("points-plans", actor, limit, cursor, organization);
        var organizations = allowed.filter(organization);
        if (classification.isEmpty() || organization != null && read.includes(organization) || read.platform()) {
            return page.result(plans.plans(organizations, page.offset(), page.fetch()).stream().map(PointsPlanService::view).toList());
        }

        var visible = new ArrayList<Map<String,Object>>();
        int skip = page.offset();
        int batchSize = 100;
        for (int offset = 0; ; offset += batchSize) {
            var batch = plans.plans(organizations, offset, batchSize);
            for (var plan : batch) {
                if (!read.includes(plan.organization())
                        && (!classification.includes(plan.organization()) || !hasClassification(plan))) continue;
                if (skip > 0) {
                    skip--;
                    continue;
                }
                visible.add(view(plan));
                if (visible.size() == page.fetch()) return page.result(visible);
            }
            if (batch.size() < batchSize) return page.result(visible);
        }
    }

    public boolean hasPlans(String organization) {
        return !plans.plans(Set.of(organization), 0, 1).isEmpty();
    }

    public boolean hasClassification(String organization) {
        int batchSize = 100;
        for (int offset = 0; ; offset += batchSize) {
            var batch = plans.plans(Set.of(organization), offset, batchSize);
            if (batch.stream().anyMatch(this::hasClassification)) return true;
            if (batch.size() < batchSize) return false;
        }
    }

    private boolean hasClassification(Plan plan) {
        var policies = new HashMap<String,JsonNode>();
        return PointsClassification.hasVisible(entries.classificationFacts(plan.id(), plan.organization(), null, null),
                revision -> policies.computeIfAbsent(revision, id -> policy(requireRevision(plan.id(), id))));
    }

    public Map<String,Object> get(long actor, String id) {
        var scope = authorization.read(actor, READ);
        var plan = requirePlan(id, false);
        scope.require(plan.organization());
        return view(plan);
    }

    public Map<String,Object> revisions(long actor, String id, int limit, String cursor) {
        var scope = authorization.read(actor, READ);
        var plan = requirePlan(id, false);
        scope.require(plan.organization());
        var page = page("points-revisions", actor, limit, cursor, id);
        return page.result(plans.revisions(id, page.offset(), page.fetch()).stream()
                .map(row -> view(plan, row)).toList());
    }

    public Map<String,Object> revision(long actor, String id, String revision) {
        var scope = authorization.read(actor, READ);
        var plan = requirePlan(id, false);
        scope.require(plan.organization());
        return view(plan, requireRevision(id, revision));
    }

    public JsonNode create(long actor, String key, JsonNode body) {
        fields(body, "organizationId", "name");
        String organization = id(body, "organizationId");
        String name = text(body, "name", 200);
        var decision = authorization.begin(actor);
        authorization.requireWrite(decision, organization, POINTS_POLICY_MANAGE);
        return PointsCommandReceipts.execute(receipts, json, actor, "ADMIN", "points-create-plan", organization,
                key, body, () -> {
                    people.requireOrganization(organization);
                    String plan = id();
                    plans.create(plan, organization, name);
                    return view(requirePlan(plan, false));
                }, true);
    }

    public JsonNode retire(long actor, String id, String key) {
        var decision = authorization.begin(actor);
        var plan = requirePlan(id, true);
        authorization.requireWrite(decision, plan.organization(), POINTS_POLICY_MANAGE);
        return PointsCommandReceipts.execute(receipts, json, actor, "ADMIN", "points-retire-plan", id,
                key, null, () -> {
                    requireActive(plan);
                    plans.retire(id);
                    return view(requirePlan(id, false));
                }, true);
    }

    public JsonNode publish(long actor, String id, String key, JsonNode body) {
        fields(body, "expectedVersion", "effectiveFrom", "rules", "classificationRules", "historyVisibility", "settings");
        String expected = text(body, "expectedVersion", 128);
        var date = date(text(body, "effectiveFrom", 10), "effectiveFrom");
        PointsPlanRules.validate(body);
        var decision = authorization.begin(actor);
        var plan = requirePlan(id, true);
        authorization.requireWrite(decision, plan.organization(), POINTS_POLICY_MANAGE);
        return PointsCommandReceipts.execute(receipts, json, actor, "ADMIN", "points-publish-plan", id,
                key, body, () -> {
                    requireActive(plan);
                    if (!expected.equals(Long.toString(plan.version())))
                        throw conflict("points-stale-version", "计分方案版本已变化");
                    if (plan.latestRevisionId() != null
                            && !date.isAfter(requireRevision(id, plan.latestRevisionId()).effectiveFrom()))
                        throw conflict("points-policy-mismatch", "新版本的生效日必须晚于上一版");
                    var sources = new java.util.HashMap<String,String>();
                    for (var rule : body.path("rules"))
                        if (rule.has("source")) sources.put(rule.path("project").asText(),rule.path("source").asText());
                    if (!sources.isEmpty()) {
                        for (var previous : plans.effectiveThrough(id, date)) {
                            for (var old : policy(previous).path("rules")) {
                                var source = sources.get(old.path("project").asText());
                                if (source != null && !source.equals(old.path("source").asText()))
                                    throw conflict("points-policy-mismatch","自定义项目不能变更来源");
                            }
                        }
                    }
                    var policy = json.createObjectNode();
                    for (String field : new String[]{"rules", "classificationRules", "historyVisibility", "settings"})
                        policy.set(field, body.get(field));
                    var row = new Revision(id(), id, date, policy.toString(), receipts.now());
                    plans.publish(row);
                    plans.advance(id, row.id());
                    return view(plan, row);
                }, true);
    }

    public Plan requirePlan(String id, boolean lock) {
        var row = plans.plan(id, lock);
        if (row == null) throw missingPlan();
        return row;
    }

    public Set<String> projectsThrough(String plan, java.time.LocalDate through) {
        var projects = new java.util.HashSet<String>();
        for (var revision : plans.effectiveThrough(plan, through))
            policy(revision).path("rules").forEach(rule -> projects.add(rule.path("project").asText()));
        return projects;
    }

    public Revision requireRevision(String plan, String revision) {
        var row = plans.revision(plan, revision);
        if (row == null) throw missingPlan();
        return row;
    }

    private static void requireActive(Plan plan) {
        if (!"ACTIVE".equals(plan.status())) throw conflict("points-state-conflict", "计分方案已停用");
    }

    private static ContractProblemException missingPlan() {
        return ContractProblemException.notFound("积分方案或版本不存在");
    }

    public static Map<String,Object> view(Plan plan) {
        return wire("planId", plan.id(), "organizationId", plan.organization(), "name", plan.name(),
                "status", plan.status(), "version", Long.toString(plan.version()), "latestRevisionId", plan.latestRevisionId());
    }

    public Map<String,Object> view(Plan plan, Revision row) {
        var policy = policy(row);
        return wire("planId", plan.id(), "revisionId", row.id(), "organizationId", plan.organization(),
                "planName", plan.name(), "effectiveFrom", row.effectiveFrom().toString(),
                "rules", policy.get("rules"), "classificationRules", policy.get("classificationRules"),
                "settings", policy.get("settings"), "historyVisibility", policy.get("historyVisibility"), "publishedAt", wireTime(row.publishedAt()));
    }
    public JsonNode policy(Revision row) {
        try {
            return json.readTree(row.policy());
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unreadable points policy", failure);
        }
    }
}
