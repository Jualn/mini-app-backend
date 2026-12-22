package cn.jualn.miniapp.module.post.service.mentor;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Summary;
import cn.jualn.miniapp.module.post.mapper.MentorQuestionMapper;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import java.time.Clock;
import java.util.Objects;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;
import cn.jualn.miniapp.module.post.mapper.MentorQuestionMapper.AnswerCount;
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
        return summaries(List.of(id)).get(id);
    }

    @Transactional(isolation=Isolation.REPEATABLE_READ)
    public Map<Long, Summary> summaries(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        var rows = questions.questions(ids);
        if (rows.isEmpty()) return Map.of();
        var counts = questions.answerCounts(ids).stream().collect(Collectors.toMap(AnswerCount::postId, row -> row));
        var result = new HashMap<Long, Summary>();
        var now = PlatformTime.businessNow(clock);
        for (var post : rows) {
            var answers = counts.get(post.getId());
            if (post.getQuestionVersion() == null || (answers != null && answers.unknownCount() > 0)) throw unavailable();
            int retained = answers == null ? 0 : answers.publishedCount();
            boolean locked = Boolean.TRUE.equals(post.getQuestionContentLocked());
            if (retained > 0 && !locked) throw unavailable();
            int count = PostPublicAccess.visible(post, now) ? retained : 0;
            result.put(post.getId(), new Summary(post.getQuestionVersion(), count == 0 ? "UNANSWERED" : "ANSWERED",
                    count, locked, PlatformTime.toApi(now)));
        }
        return result;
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
