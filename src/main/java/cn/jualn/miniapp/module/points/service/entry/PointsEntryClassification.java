package cn.jualn.miniapp.module.points.service.entry;

import cn.jualn.miniapp.module.points.model.ServiceHoursProblems;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;

import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper;
import cn.jualn.miniapp.module.points.mapper.PointsEntryMapper.Fact;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Plan;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.POINTS_CLASSIFICATION_REVIEW;
import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.text;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.choice;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.fields;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;

import static cn.jualn.miniapp.module.points.service.entry.PointsScoring.PROJECTS;
import static cn.jualn.miniapp.module.points.service.entry.PointsScoring.wireVersion;

/** Resolves verified same-activity conflicts under the existing plan and source-record locks. */
@Service
@RequiredArgsConstructor
public class PointsEntryClassification {
    private final PointsPlanService planService;
    private final PointsEntryMapper entries;
    private final ServiceHoursMapper clock;
    private final ServiceHoursAuthorization authorization;
    private final ObjectMapper json;
    private final PointsQueryService queries;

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
                    .findFirst().orElseThrow(ServiceHoursProblems::missing);
            authorization.independentActor(actor, row.personId());
            if (row.activityId() == null) throw conflict("points-classification-unresolved", "积分明细没有可验证的同源活动");
            var group = sameActivity(plan, row);
            group.stream().map(Fact::recordId).sorted().forEach(entries::lockRecord);
            group = sameActivity(plan, row);
            row = group.stream().filter(f -> entryId.equals(f.id())).findFirst().orElseThrow(ServiceHoursProblems::missing);
            if (!wireVersion(row).equals(text(body, "expectedVersion", 128)))
                throw conflict("points-stale-version", "积分明细版本已变化");
            var revision = body.path("revision");
            fields(revision, "planId", "revisionId");
            if (!planId.equals(id(revision, "planId")) || !row.revisionId().equals(id(revision, "revisionId")))
                throw conflict("points-policy-mismatch", "选择的规则版本已经变化");
            var evidence = queries.classificationEvidence(plan, row.from(), row.through());
            if (!"EFFECTIVE".equals(row.state()) || !"PENDING".equals(PointsClassification.resolution(evidence.policy(), row, group)))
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
            return receipt(evidence.result().apply(sameActivity(plan, row), entryId));
        }, true);
    }

    /** Only the historic classification receipt owns this ordered, null-omitting shape. */
    private static java.util.Map<String,Object> receipt(PointsQueryService.EntryDetail entry) {
        return wire("entryId", entry.entryId(), "personId", entry.personId(), "organizationId", entry.organizationId(),
                "plan", entry.plan(), "project", entry.project(), "creditedOn", entry.creditedOn(),
                "scopePeriod", entry.scopePeriod(), "source", entry.source(), "state", entry.state(),
                "reasonCode", entry.reasonCode(), "title", entry.title(), "statusText", entry.statusText(),
                "points", entry.points(), "minutes", entry.minutes(), "postedAt", wireTime(entry.postedAt()),
                "updatedAt", wireTime(entry.updatedAt()), "version", entry.version(),
                "previousPoints", entry.previousPoints(), "changeReason", entry.changeReason());
    }

    private List<Fact> sameActivity(Plan plan, Fact row) {
        return entries.service(plan.id(), Set.of(row.personId()), row.organizationId(), null, row.from(), row.through())
                .stream().filter(f -> row.activityId().equals(f.activityId()) && row.from().equals(f.from())
                        && row.through().equals(f.through())).toList();
    }

}
