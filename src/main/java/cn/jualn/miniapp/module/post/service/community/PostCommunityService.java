package cn.jualn.miniapp.module.post.service.community;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.api.CommunityLifecycle;
import cn.jualn.miniapp.module.post.api.CommunityPageLimits;
import cn.jualn.miniapp.module.post.api.PostAuthorNotice;
import cn.jualn.miniapp.module.post.api.PostSafetyChecks;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.author.CreatePostCommand;
import cn.jualn.miniapp.module.post.service.author.PostContentRules;
import cn.jualn.miniapp.module.post.service.author.PostService;
import cn.jualn.miniapp.module.post.service.community.CommunityPost.*;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.post.service.personal.PersonalPostDetails;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.Clock;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Private community use cases. Receipts never contain a public content snapshot. */
@Service @RequiredArgsConstructor
public class PostCommunityService {
    private final PostMapper posts;
    private final Clock clock;
    private final PersonalPostDetails details;
    private final PostService writer;
    private final PostSafetyChecks safety;
    private final cn.jualn.miniapp.module.media.api.MediaService mediaWriter;
    private final UserAccountService accounts;
    private final PlatformTransactionManager transactions;
    private final CommunitySubmissions submissions;
    private final cn.jualn.miniapp.module.audit.service.safety.CommunitySafetyStates safetyStates;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<GrowthRecordAccess> growth;

    public Submission create(CreatePostCommand command, String key) {
        long actor = UserContext.requireUserId();
        CommunitySubmissions.validateKey(key);
        String hash = submissions.fingerprint(command);
        if (key != null) {
            var old = submissions.creationReceipt("POST", key);
            if (old != null) {
                CommunitySubmissions.requireSameFingerprint(old.fingerprint(), hash);
                return submission(owned(old.targetId()));
            }
        }
        command.setAttachmentItems(mediaWriter.prepareNewAttachments(TargetType.POST,command.getAttachmentItems()));
        accounts.assertCommunityContentAllowed(actor);
        boolean normal = command.getPostType() == PostType.NORMAL;
        if (!normal && (command.getContent()==null || command.getContent().isBlank())) throw PostProblems.invalid("content","REQUIRED","A question requires text");
        {
            PostContentRules.validate(command.getContent(), command.getAttachmentItems());
            String text = Objects.toString(command.getTitle(), "") + "\n" + Objects.toString(command.getContent(), "");
            if (!cn.jualn.miniapp.common.web.MobileWebRequest.active()) safety.check(actor, 0, text.isBlank() ? null : text, List.of());
        }
        return new TransactionTemplate(transactions).execute(tx -> {
            Long id = submissions.intent("POST", key, hash, () -> writer.createPost(command).getId());
            return submission(owned(id));
        });
    }

    public Submission receipt(String key) {
        var receipt = submissions.creationReceipt("POST", key);
        if (receipt == null || receipt.targetId() == null) throw missing();
        return submission(owned(receipt.targetId()));
    }

    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Mine mine(long id) { var post = owned(id); return new Mine(details.representation(post), submission(post)); }
    public Page<Mine> mine(String cursor,int size) {return mine(cursor,size,"NORMAL");}
    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Page<Mine> mine(String cursor, int size,String postType) {
        CommunityPageLimits.personal(postType, size);
        long actor = UserContext.requireUserId();
        String context = "my-posts/" + actor+"/"+postType;
        String pos = QueryBoundCursor.decode(cursor, context);
        Long after = id(pos);
        var mineQuery=new LambdaQueryWrapper<Post>();PostPublicAccess.excludeGrowth(mineQuery);
        var rows = posts.selectList(mineQuery.eq(Post::getUserId, actor)
                .eq(!"ALL".equals(postType),Post::getPostType, postType).lt(after != null, Post::getId, after)
                .orderByDesc(Post::getId).last("LIMIT " + (size + 1)));
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        var representations = details.representations(page);
        var states = safetyStates.latestStates(1, page.stream().map(Post::getId).toList());
        boolean canWrite = page.stream().anyMatch(post -> !Boolean.TRUE.equals(post.getAdminHidden()))
                && accounts.canWriteCommunityContent(actor);
        var now = PlatformTime.businessNow(clock);
        var items = page.stream().map(post -> {
            var base = PostLifecycle.current(post, now);
            var review = states.get(post.getId());
            String state = review == null ? base.safety() : review.resolve(post.getAuditRevision(), base.safety());
            return new Mine(representations.get(post.getId()), submission(post, base, state, canWrite));
        }).toList();
        return new Page<>(items, more,
                more ? QueryBoundCursor.encode(page.get(page.size()-1).getId().toString(), context) : null);
    }

    private Post owned(Long id) {
        long actor = UserContext.requireUserId();
        Post p = id == null ? null : posts.selectById(id);
        if(p!=null && growth.getObject().link(id)!=null)throw missing();
        if (p == null || !Objects.equals(actor, p.getUserId()) || !PostType.isCommunityCode(p.getPostType())) throw missing();
        return p;
    }

    private Submission submission(Post p) {
        var base=PostLifecycle.current(p, PlatformTime.businessNow(clock));
        var state=safetyStates.current(1,p.getId(),p.getAuditRevision(),base.safety());
        return submission(p, base, state, !base.authorDeleted() && !base.adminHidden()
                && accounts.canWriteCommunityContent(p.getUserId()));
    }

    private Submission submission(Post p, CommunityLifecycle base, String state, boolean canWrite) {
        var life=new CommunityLifecycle(base.acceptedAt(),base.submissionVersion(),base.effectiveVersion(),base.visibility(),state,base.authorDeleted(),base.adminHidden(),base.temporaryVisibleUntil());
        var actions = new ArrayList<String>();
        if (!life.authorDeleted()) {
            actions.add("VIEW"); actions.add("DELETE");
            if (!life.adminHidden() && canWrite) {
                actions.add("EDIT"); if (!"PASSED".equals(life.safety())) actions.add("RESUBMIT");
            }
        }
        return new Submission(p.getId(), life, actions, PostAuthorNotice.forSafety(life.safety(),life.adminHidden(),life.acceptedAt()));
    }

    private static Long id(String value) { if(value==null)return null; try { long id=Long.parseLong(value); if(id>0)return id; } catch(NumberFormatException ignored) { } throw QueryBoundCursor.invalid(); }
    private static ContractProblemException missing() { return ContractProblemException.notFound("帖子不存在"); }
}
