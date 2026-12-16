package cn.jualn.miniapp.module.post.service.mentor;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Summary;
import cn.jualn.miniapp.module.post.mapper.MentorQuestionMapper;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import java.time.Clock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service @RequiredArgsConstructor
public class MentorQuestions {
    private final PostMapper posts;
    private final MentorQuestionMapper questions;
    private final PostPublicAccess access;
    private final Clock clock;
    public void requireKnownFilter(cn.jualn.miniapp.module.post.service.query.PostFeedQuery query) {if(questions.unknownFiltered(query)>0)throw unavailable();}
    @Transactional(isolation=Isolation.REPEATABLE_READ)
    public Summary summary(long id) {
        var p=posts.includingDeleted(id);
        if(p==null || !"MENTOR_QA".equals(p.getPostType()))return null;
        if(p.getQuestionVersion()==null || questions.unknownAnswers(id)>0)throw unavailable();
        int retainedAnswers=questions.publicAnswers(id,p.getQuestionVersion());
        if(retainedAnswers>0 && !Boolean.TRUE.equals(p.getQuestionContentLocked()))throw unavailable();
        int count=PostPublicAccess.visible(p,PlatformTime.businessNow(clock))?retainedAnswers:0;
        return new Summary(p.getQuestionVersion(),count==0?"UNANSWERED":"ANSWERED",count,Boolean.TRUE.equals(p.getQuestionContentLocked()),PlatformTime.toApi(PlatformTime.businessNow(clock)));
    }
    public boolean matchesVersion(long id,String version) {var p=posts.lockPost(id);return p!=null && Objects.equals(version,p.getQuestionVersion());}
    @Transactional(propagation=Propagation.MANDATORY)
    public String accepting(long id,String version) {
        access.require(id,true);var p=posts.lockPost(id);
        if(p.getQuestionVersion()==null)throw unavailable();
        if(version==null || version.isBlank())throw cn.jualn.miniapp.module.post.PostProblems.invalid("questionVersion","REQUIRED","Read the current question version");
        if(!Objects.equals(version,p.getQuestionVersion()))throw ContractProblemException.conflict("mentor-question-version-stale","Question content changed");
        return p.getQuestionVersion();
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean firstPublication(long id,String version) {
        access.require(id,true);var p=posts.lockPost(id);
        if(!Objects.equals(version,p.getQuestionVersion()))return false;
        if(questions.freeze(id,version)!=1)throw new IllegalStateException("Question publication changed");
        return true;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void edit(long id,boolean contentChanged) {
        var p=posts.lockPost(id);if(!"MENTOR_QA".equals(p.getPostType()))return;
        if(p.getQuestionVersion()==null)throw unavailable();
        if(contentChanged && Boolean.TRUE.equals(p.getQuestionContentLocked()))throw ContractProblemException.conflict("mentor-question-content-locked","The question has a published formal answer");
        if(contentChanged)questions.version(id,java.util.UUID.randomUUID().toString());
    }
    private static ContractProblemException unavailable() {return cn.jualn.miniapp.module.post.PostProblems.problem(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"mentor-qualification-unavailable","Historical question or answer evidence cannot be established");}
}
