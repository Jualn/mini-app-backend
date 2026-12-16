package cn.jualn.miniapp.module.audit.service.safety;

import cn.jualn.miniapp.module.audit.model.SafetyReviewProjection.*;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.audit.entity.ContentSafetyReview;
import cn.jualn.miniapp.module.audit.mapper.ContentSafetyReviewMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.ReviewAttachment;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers;
import cn.jualn.miniapp.module.content.model.AdminQaProjection;
import cn.jualn.miniapp.module.post.service.governance.PostGovernanceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Content safety only. Domain owners apply effects; log IDs remain stable compatibility anchors. */
@Service @RequiredArgsConstructor
public class ContentSafetyReviewService {
    private final ContentSafetyReviewMapper mapper;
    private final ObjectMapper json;
    private final cn.jualn.miniapp.module.content.service.target.AdminQaContextReader qa;

    private final ObjectProvider<MentorAnswers> mentorAnswers;
    private final ObjectProvider<PostGovernanceService> posts;
    private final ObjectProvider<CommentGovernanceService> comments;
    public static boolean supported(AuditScene scene) {return scene==AuditScene.POST || scene==AuditScene.COMMENT;}
    public AdminQaProjection.QaContext qaContext(ContentSafetyReview round) {
        if(!"POST".equals(round.getResourceNamespace()) || round.getSnapshotQaRelation()==null) return null;
        return qa.safety(ReviewEvidenceJson.decode(json, round.getSnapshotQaRelation(),AdminQaProjection.Relation.class));
    }
    public void guardMentorPublication(long task,long reviewer) {var r=mapper.find(task);if(r!=null && r.getTargetType()==4)mentorAnswers.getObject().guardPublication(r.getTargetId(),reviewer);}
    public ContentSafetyReview find(long task) {return mapper.find(task);}
    public ContentSafetyReview forCheck(long check) {return mapper.forCheck(check);}
    public ContentSafetyReview lock(long task) {return mapper.lock(task);}
    static boolean terminal(String state) {return Set.of("approved","rejected","superseded","cancelled","invalidated").contains(state);}
    /** Parent -> root -> comment -> review is the same order as domain comment writes. */
    public String invalidation(ContentSafetyReview r,boolean lock) {
        if(lock && r.getTargetType()==4)mentorAnswers.getObject().guardPublication(r.getTargetId());
        if(r.getTargetType()==1) {
            var p=lock?mapper.lockPost(r.getTargetId()):mapper.post(r.getTargetId());
            if(p==null || p.getDeletedAt()!=null || p.getStatus()==4) return "target-deleted";
            if(!Objects.equals(p.getAuditRevision(),r.getBusinessRevision()) || !Objects.equals(p.getContent(),r.getSnapshotContent()) || !Objects.equals(p.getTitle()==null?"":p.getTitle(),r.getSnapshotTitle())) return "target-changed";
            if(p.getStatus()!=1 && p.getStatus()!=2) return "target-unpublished";
            return null;
        }
        var c=mapper.comment(r.getTargetId());if(c==null) return "target-deleted";
        boolean subject=switch(c.getTargetType()) {
            case 1 -> {var p=lock?mapper.lockPost(c.getTargetId()):mapper.post(c.getTargetId());yield p!=null && p.getDeletedAt()==null && p.getStatus()==2 && !Boolean.TRUE.equals(p.getAdminHidden()) && (Integer.valueOf(1).equals(p.getAuditStatus()) || Boolean.TRUE.equals(p.getCommunityVersion()) && p.getTemporaryVisibleUntil()!=null && LocalDateTime.now(TimeConfig.BUSINESS_ZONE).isBefore(p.getTemporaryVisibleUntil()));}
            case 2 -> "1".equals(lock?mapper.lockActivity(c.getTargetId()):mapper.activity(c.getTargetId()));
            case 3 -> "1".equals(lock?mapper.lockEvent(c.getTargetId()):mapper.event(c.getTargetId()));
            default -> false;
        };
        if(subject && c.getTargetType()==1 && c.getQuestionVersion()!=null) {var question=lock?mapper.lockPost(c.getTargetId()):mapper.post(c.getTargetId());if(question==null || !Objects.equals(c.getQuestionVersion(),question.getQuestionVersion()))return "subject-unavailable";}
        if(!subject) return "subject-unavailable";
        if(c.getParentId()!=null) {var root=lock?mapper.lockComment(c.getParentId()):mapper.comment(c.getParentId());if(root==null || (!(root.getStatus()==1 && root.getDeletedAt()==null) && !(Boolean.TRUE.equals(c.getCommunityThread()) && java.util.Set.of(3,4).contains(root.getStatus()))) || !Objects.equals(root.getTargetType(),c.getTargetType()) || !Objects.equals(root.getTargetId(),c.getTargetId())) return "subject-unavailable";}
        if(lock) c=mapper.lockComment(r.getTargetId());
        if(c==null || c.getDeletedAt()!=null || c.getStatus()==3 || c.getStatus()==4) return "target-deleted";
        if(!Objects.equals(c.getContent()==null?"":c.getContent(),r.getSnapshotContent())) return "target-changed";
        var expected=attachments(r).stream().findFirst().map(ReviewAttachment::getUrl).orElse(null);
        if(!Objects.equals(expected,c.getImageUrl())) return "target-changed";
        return c.getStatus()==0?null:"target-unpublished";
    }
    private String state(ContentSafetyReview r) {return !terminal(r.getState()) && invalidation(r,false)!=null?"invalidated":r.getState();}
    public Round projection(ContentSafetyReview r) {
        String state=state(r);return new Round(r.getSubmissionVersion(),r.getScene(),r.getResourceNamespace(),r.getGrowthOrganizationId()==null?new BusinessTarget("PLATFORM"):new BusinessTarget("ORGANIZATION",r.getGrowthOrganizationId()),r.getPreviousTaskId()==null?"initial":"resubmission",state,str(r.getPreviousTaskId()),str(r.getSupersededByTaskId()),r.getDecisionOrigin(),"invalidated".equals(state)?(r.getInvalidationReason()!=null?r.getInvalidationReason():invalidation(r,false)):null);
    }
    private static String str(Long value) {return value==null?null:value.toString();}
    public List<ReviewAttachment> attachments(ContentSafetyReview r) {return List.of(ReviewEvidenceJson.decode(json, r.getSnapshotAttachments(),ReviewAttachment[].class));}
    public Evidence evidence(ContentSafetyReview r) {
        var checks=mapper.checks(r.getTaskId());
        boolean complete=checks.size()>=r.getExpectedChecks() && checks.stream().filter(c->checks.stream().noneMatch(n->Objects.equals(n.getSupersedesCheckId(),c.getAuditLogId()))).count()==r.getExpectedChecks()
            && checks.stream().filter(c->checks.stream().noneMatch(n->Objects.equals(n.getSupersedesCheckId(),c.getAuditLogId()))).allMatch(c->"succeeded".equals(c.getExecutionState()) && !"unknown".equals(c.getResult()) && c.getProviderFacts()!=null);
        return new Evidence(r.getSubmissionVersion(),complete,checks.stream().map(c->new Check(c.getAuditLogId().toString(),c.getInputReference(),true,c.getExecutionState(),c.getResult(),"wechat-content-security",c.getWxTraceId(),c.getProviderFacts()==null?null:ReviewEvidenceJson.decode(json, c.getProviderFacts(),Facts.class),str(c.getSupersedesCheckId()))).toList());
    }
    public static List<Check> activeChecks(Evidence evidence) {
        var replaced=evidence.checks().stream().map(Check::supersedesCheckId).filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        return evidence.checks().stream().filter(c->!replaced.contains(c.checkId())).toList();
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void observe(long log,String raw) {
        var r=mapper.forCheck(log);if(r==null) return;
        mapper.lock(r.getTaskId());
        var observation=ContentSafetyResults.interpret(json,raw);
        var current=mapper.check(log);
        var facts=observation.facts();
        if(current.getProviderFacts()!=null) {
            var previous=ReviewEvidenceJson.decode(json, current.getProviderFacts(),Facts.class);
            if(previous.detail()!=null && !Objects.equals(previous.detail(),facts.detail())) {
                var observations=new ArrayList<Object>();
                observations.add(ReviewEvidenceJson.decode(json, previous.detail(),Object.class));
                if(facts.detail()!=null) observations.add(ReviewEvidenceJson.decode(json, facts.detail(),Object.class));
                facts=new Facts(facts.resultCode(),facts.suggestion(),facts.matchedLabels(),ReviewEvidenceJson.encode(json, Map.of("observations",observations)));
            }
        }
        mapper.complete(log,observation.execution(),observation.result(),ReviewEvidenceJson.encode(json, facts));
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void finishManual(ContentSafetyReview r,boolean approved) {
        r.setState(approved?"approved":"rejected");r.setDecisionOrigin("manual");r.setDecidedAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE));mapper.save(r);
    }
    /** Called by the durable audit.completed handler, inside its consumption transaction. */
    @Transactional(propagation=Propagation.MANDATORY)
    public void reconcile(long log) {
        var r=mapper.forCheck(log);if(r==null || r.isManualIntake()) return;
        String inactive=invalidation(r,true);r=mapper.lock(r.getTaskId());if(terminal(r.getState())) return;
        if(inactive!=null) {if(r.getTargetType()==4)mentorAnswers.getObject().invalidateChanged(r.getTargetId());r.setState("invalidated");r.setInvalidationReason(inactive);mapper.save(r);return;}
        var evidence=evidence(r);
        String next;
        if(activeChecks(evidence).stream().anyMatch(c->Set.of("failed","unknown").contains(c.executionState()))) next="check-failed";
        else if(!evidence.complete()) next="checking";
        else if(activeChecks(evidence).stream().anyMatch(c->"reject".equals(c.result()))) next="rejected";
        else if(activeChecks(evidence).stream().anyMatch(c->"review".equals(c.result()))) next="pending";
        else next="approved";
        if(r.getTargetType()==1 && Set.of("checking","check-failed").contains(next)
            && activeChecks(evidence).stream().anyMatch(c->Set.of("review","reject").contains(c.result()) || Set.of("unknown","failed").contains(c.executionState())))
            posts.getObject().applyContentSafety(r.getTargetId(),r.getBusinessRevision(),"check-failed".equals(next)?"check-failed":"pending");
        if(r.getTargetType()==4 && "POST".equals(r.getResourceNamespace()) && "check-failed".equals(next)) comments.getObject().applyContentSafety(r.getTargetId(),next);
        if(next.equals(r.getState())) return;
        if(Set.of("approved","rejected","pending").contains(next)) {
            if(r.getTargetType()==1) posts.getObject().applyContentSafety(r.getTargetId(),r.getBusinessRevision(),next);
            else comments.getObject().applyContentSafety(r.getTargetId(),next);
        }
        r.setState(next);if(next.equals("approved") || next.equals("rejected")) {r.setDecisionOrigin("automatic");r.setDecidedAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE));}mapper.save(r);
    }
}
