package cn.jualn.miniapp.module.points.service.appeal;

import cn.jualn.miniapp.module.points.service.entry.PointsEntrySource;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.hours.ServiceHoursService;

import cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.assessment.PointsAssessments;
import cn.jualn.miniapp.module.points.service.competition.CompetitionClaims;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;

import cn.jualn.miniapp.module.learningtask.api.LearningReviewCorrections;
import cn.jualn.miniapp.module.learningtask.api.ReviewCorrectionCommand;
import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.PointsAssessmentMapper;
import cn.jualn.miniapp.module.points.mapper.PointsAssessmentMapper.Appeal;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.PointsReportMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.assessment.PointsAssessments.*;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.numericId;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.model.PointsPage.page;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class PointsAppeals {
    private final PointsAssessmentMapper db;
    private final ServiceHoursMapper store;
    private final PointsReportMapper reportMapper;
    private final ServiceHoursAuthorization auth;
    private final PointsAssessments assessments;
    private final PointsAppealNotifications notifications;
    private final PointsQueryService queries;
    private final ServiceHoursService hours;
    private final CompetitionClaims competitions;
    private final LearningReviewCorrections learning;
    private final PointMaterialService materials;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;

    private Map<String,Object> personal(Map<String,Object> row) {
        var result = new LinkedHashMap<String,Object>();
        for (var key : List.of("appealId","organizationId","version","status","request","submittedAt","decisionReason","decidedAt"))
            if (row.containsKey(key)) result.put(key,row.get(key));
        return result;
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record AppealRequest(String planId, String entryId, String entryVersion, String noticeId, String reason, List<String> fileIds) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record PersonalAppeal(String appealId, String organizationId, String version, String status, AppealRequest request,
                                 String submittedAt, String decisionReason, String decidedAt) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record AppealEvidence(PointsEntrySource source, String version, String summary, Integer recognizedMinutes,
                                 String award, String occurredOn) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record ManagedAppeal(String appealId, String organizationId, String version, String status, AppealRequest request,
                                String submittedAt, String sourceSummary, List<AppealEvidence> evidence, JsonNode proposal,
                                String reviewReason, String reviewerId, String decisionReason, String confirmerId, String decidedAt) {}

    public PageResult<PersonalAppeal> mine(long user, int limit, String cursor) {
        var person = auth.self(user);
        return page("my-appeals",user,limit,cursor,person).sliceResult(db.mine(person).stream()
                .map(a -> json.convertValue(personal(assessments.read(a.representation())), PersonalAppeal.class)).toList());
    }

    public PersonalAppeal myAppeal(long user, String id) {
        var person = auth.self(user);
        var row = db.appeal(id,false);
        if (row == null || !person.equals(row.person())) throw missing();
        return json.convertValue(personal(assessments.read(row.representation())), PersonalAppeal.class);
    }

    public JsonNode create(long user, String key, JsonNode body) {
        var person = auth.self(user);
        var binding = people.currentAccountBinding(user);
        if (binding == null || !person.equals(binding.personId())) throw denied();
        boolean notice = body.has("noticeId");
        if (notice) fields(body,"noticeId","reason","fileIds");
        else fields(body,"planId","entryId","entryVersion","reason","fileIds");
        text(body,"reason",2000);
        var files = body.has("fileIds") ? ids(body,"fileIds",9) : List.<String>of();
        var target = notice ? "notice:"+id(body,"noticeId") : "entry:"+id(body,"planId")+":"+id(body,"entryId");
        return PointsCommandReceipts.execute(store,json,user,"USER","appeal-create",person,key,body,() -> {
            String org;
            String noticeId = null;
            List<Map<String,Object>> evidence = new ArrayList<>();
            if (notice) {
                noticeId = id(body,"noticeId");
                var publication = db.notice(noticeId);
                if (publication == null) throw missing();
                var batch = db.assessment(publication.assessment(),true);
                if (batch == null || !assessments.visible(db.notice(noticeId),person,store.now(),true)) throw missing();
                org = batch.organization();
                for (var fact : frozenEvidence(noticeId,person)) {
                    evidence.add(wire("source",fact.get("source"),"version",fact.get("version"),"summary",fact.get("summary"),
                            "recognizedMinutes",fact.get("recognizedMinutes"),"occurredOn",fact.get("occurredOn")));
                }
            } else {
                var entry = queries.myEntry(user,id(body,"planId"),id(body,"entryId")).evidence();
                if (!text(body,"entryVersion",128).equals(entry.version())) throw staleVersion();
                org = entry.organizationId();
                evidence.add(wire("source",entry.source(),"version",entry.version(),
                        "summary",entry.title(),"recognizedMinutes",entry.minutes()));
            }
            var id = id();
            var now = store.now();
            var value = wire("appealId",id,"organizationId",org,"version","1","status","SUBMITTED",
                    "request",body,"submittedAt",wireTime(now),"evidence",evidence);
            try {
                db.insertAppeal(new Appeal(id,org,person,user,now,noticeId,hash(target),"SUBMITTED",1,
                        json.valueToTree(value).toString()));
            } catch (DuplicateKeyException duplicate) {
                throw conflict("points-state-conflict","同一目标已有未结异议");
            }
            materials.bindAppeal(user,binding.bindingId(),id,files);
            return personal(value);
        },true);
    }

    public PageResult<ManagedAppeal> list(long actor, String org, String status, int limit, String cursor) {
        auth.read(actor,POINTS_APPEAL_REVIEW,POINTS_APPEAL_CONFIRM).require(org);
        var rows = db.appeals(org).stream().filter(a -> status == null || status.equals(a.status()))
                .filter(a -> !people.historicallyBound(a.person(),actor))
                .map(a -> json.convertValue(assessments.read(a.representation()), ManagedAppeal.class)).toList();
        return page("points-appeals",actor,limit,cursor,org,status).sliceResult(rows);
    }

    private Appeal authorized(long actor, String id) {
        var decision = auth.begin(actor);
        var row = db.appeal(id,false);
        if (row == null || !auth.availableScope(decision,POINTS_APPEAL_REVIEW,POINTS_APPEAL_CONFIRM)
                .includes(row.organization()) || people.historicallyBound(row.person(),actor)) throw missing();
        return row;
    }

    public ManagedAppeal get(long actor, String id) {
        return json.convertValue(assessments.read(authorized(actor,id).representation()), ManagedAppeal.class);
    }

    public PointMaterial.Access file(long actor, String id, String file) {
        var row = authorized(actor,id);
        JsonNode data = json.valueToTree(assessments.read(row.representation()));
        if (!data.at("/request/fileIds").isArray() || !ids(data.path("request"),"fileIds",9).contains(file)) throw missing();
        return materials.appealAccess(actor,file,id,row.submittedUserId(),true);
    }

    public JsonNode decide(long actor, String id, String key, JsonNode body) {
        fields(body,"action","expectedVersion","reason","proposal");
        String action = choice(body,"action",Set.of("RECOMMEND","CONFIRM","RETURN"));
        boolean recommend = "RECOMMEND".equals(action);
        if (recommend != body.has("proposal")) throw invalid("proposal");
        String reason = text(body,"reason",2000);
        var decision = auth.begin(actor);
        var row = db.appeal(id,true);
        if (row == null) throw missing();
        auth.requireWrite(decision,row.organization(),recommend ? POINTS_APPEAL_REVIEW : POINTS_APPEAL_CONFIRM);
        auth.independentActor(actor,row.person());
        return PointsCommandReceipts.execute(store,json,actor,"ADMIN","appeal-decide",id,key,body,() -> {
            var value = assessments.read(row.representation());
            if (!text(body,"expectedVersion",128).equals(value.get("version"))) throw staleVersion();
            if (recommend) {
                require("SUBMITTED".equals(row.status()));
                proposal(row,json.valueToTree(value.get("request")),body.path("proposal"),actor,false);
                value.put("proposal",body.get("proposal"));
                value.put("reviewReason",reason);
                value.put("reviewerId",Long.toString(actor));
                value.put("status","AWAITING_CONFIRMATION");
            } else {
                require("AWAITING_CONFIRMATION".equals(row.status()));
                if (Long.toString(actor).equals(value.get("reviewerId"))) throw denied();
                if ("RETURN".equals(action)) {
                    value.keySet().removeAll(Set.of("proposal","reviewReason","reviewerId"));
                    value.put("status","SUBMITTED");
                } else {
                    JsonNode proposed = json.valueToTree(value.get("proposal"));
                    proposal(row,json.valueToTree(value.get("request")),proposed,actor,true);
                    value.put("status","UPHOLD".equals(proposed.path("kind").asText()) ? "UPHELD" : "CONFIRMED");
                    value.put("confirmerId",Long.toString(actor));
                    value.put("decisionReason",reason);
                }
            }
            var decidedAt = store.now();
            if ("CONFIRM".equals(action)) value.put("decidedAt",wireTime(decidedAt));
            db.audit(id,row.version()+1,actor,decidedAt,json.valueToTree(wire("before",assessments.read(row.representation()),
                    "command",body,"result",value.get("status"))).toString());
            value.put("version",Long.toString(row.version()+1));
            var updated = new Appeal(id,row.organization(),row.person(),row.submittedUserId(),row.submittedAt(),
                    row.noticeId(),row.targetDigest(),(String)value.get("status"),row.version()+1,
                    json.valueToTree(value).toString());
            if (db.updateAppeal(updated) != 1) throw staleVersion();
            if ("CONFIRM".equals(action)) notifications.enqueue(updated,decidedAt);
            return value;
        },true);
    }

    private JsonNode frozenEvidence(String noticeId, String person) {
        var raw = db.evidence(noticeId,person);
        return raw == null ? json.createArrayNode() : ServiceCreditChanges.parse(json,raw);
    }

    private void proposal(Appeal appeal, JsonNode request, JsonNode proposal, long actor, boolean apply) {
        var kind = choice(proposal,"kind",Set.of("UPHOLD","RECALCULATE","SERVICE","COMPETITION","LEARNING"));
        var field = "LEARNING".equals(kind) ? "assignmentId" : "recordId";
        boolean noChange = Set.of("UPHOLD","RECALCULATE").contains(kind);
        String plan, entry, version;
        if (appeal.noticeId()!=null) {
            var notice = db.notice(appeal.noticeId());
            if (notice == null) throw missing();
            var report = reportMapper.report(notice.report());
            plan = ServiceCreditChanges.parse(json,report.specification()).at("/criteria/planId").asText();
            JsonNode match = null;
            for (var fact : frozenEvidence(notice.id(),appeal.person())) {
                if (noChange) {
                    var current = queries.appealEntry(plan,appeal.person(),fact.path("entryId").asText());
                    if ("UPHOLD".equals(kind) && !fact.path("version").asText().equals(current.version())) throw staleVersion();
                } else if (id(proposal,field).equals(fact.path("source").path(field).asText())) match = fact;
            }
            if (noChange) {
                fields(proposal,"kind");
                return;
            }
            if (match==null) throw invalid(field);
            entry = match.path("entryId").asText();
            version = match.path("version").asText();
        } else {
            plan = id(request,"planId");
            entry = id(request,"entryId");
            version = text(request,"entryVersion",128);
        }
        var current = queries.appealEntry(plan,appeal.person(),entry);
        if (!appeal.organization().equals(current.organizationId())
                || !"RECALCULATE".equals(kind) && !version.equals(current.version())) throw staleVersion();
        if (noChange) {
            fields(proposal,"kind");
            return;
        }
        var source = current.source();
        var change = proposal.path("change");
        fields(proposal,"kind",field,"change");
        if (!id(proposal,field).equals("LEARNING".equals(kind) ? source.assignmentId() : source.recordId())) throw invalid(field);
        text(change,"reason",2000);
        switch (kind) {
            case "SERVICE" -> {
                if (!"SERVICE_PARTICIPATION".equals(source.kind())) throw invalid(field);
                var action = choice(change,"action",Set.of("CORRECT","REVOKE"));
                if ("CORRECT".equals(action)) fields(change,"action","expectedVersion","minutes","reason");
                else fields(change,"action","expectedVersion","reason");
                text(change,"expectedVersion",128);
                if (apply) hours.correctAppeal(actor,id(proposal,field),appeal.person(),appeal.organization(),change);
            }
            case "COMPETITION" -> {
                if (!"COMPETITION".equals(source.kind())) throw invalid(field);
                var action = choice(change,"action",Set.of("CORRECT","REVOKE"));
                if ("CORRECT".equals(action)) fields(change,"action","expectedVersion","award","awardedOn","reason");
                else fields(change,"action","expectedVersion","reason");
                text(change,"expectedVersion",128);
                if (apply) competitions.correctAppeal(actor,id(proposal,field),appeal.person(),appeal.organization(),change);
            }
            case "LEARNING" -> {
                fields(change,"submissionId","decision","reason");
                if (!"LEARNING_TASK".equals(source.kind())
                        || !id(change,"submissionId").equals(source.submissionId())) throw invalid(field);
                var command = new ReviewCorrectionCommand(numericId(id(change,"submissionId")),
                        choice(change,"decision",Set.of("APPROVE","REJECT","REOPEN")),text(change,"reason",2000));
                if (apply) learning.correctAppeal(actor,appeal.person(),numericId(source.taskId()),
                        numericId(source.assignmentId()),command);
            }
            default -> throw invalid("kind");
        }
    }
}
