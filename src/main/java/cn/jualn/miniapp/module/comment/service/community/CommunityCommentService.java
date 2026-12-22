package cn.jualn.miniapp.module.comment.service.community;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.comment.service.author.CommentService;
import cn.jualn.miniapp.module.comment.service.author.CreateCommentCommand;
import cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.post.api.CommunityPageLimits;
import cn.jualn.miniapp.module.post.api.PostAuthorNotice;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.community.CommunitySubmissions;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class CommunityCommentService {
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<MentorAnswers> mentorAnswers;
    private final CommunityCommentMapper comments;
    private final PostPublicAccess posts;
    private final CommunitySubmissions community;
    private final CommentService writer;
    private final MediaService media;
    private final PlatformTransactionManager transactions;
    private final cn.jualn.miniapp.module.audit.service.safety.CommunitySafetyStates safetyStates;

    private final CommunityVisibility visibility;
    @org.springframework.beans.factory.annotation.Autowired private GrowthRecordAccess growth;

    public CommentSubmission create(CreateCommentCommand command, String key) {
        UserContext.requireUserId();
        CommunitySubmissions.validateKey(key);
        // The receipt fingerprints the original request, not the prepared media key.
        String hash = community.fingerprint(command);
        var old = key == null ? null : community.creationReceipt("COMMENT", key);
        if (old != null) {
            if (!hash.equals(old.fingerprint()))
                throw ContractProblemException.conflict("idempotency-key-reused", "Key already used");
            return submission(ownedComment(old.targetId()));
        }
        if (command.getImageObjectKey() != null && !command.getImageObjectKey().isBlank())
            command.setImageObjectKey(media.prepareOwnedImage(TargetType.COMMENT, command.getImageObjectKey()));
        var tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        return tx.execute(status -> submission(ownedComment(
                community.intent("COMMENT", key, hash, () -> writer.createComment(command)))));
    }

    public CommentSubmission receipt(String key) {
        var receipt = community.creationReceipt("COMMENT", key);
        if (receipt == null || receipt.targetId() == null) throw CommunityVisibility.missing();
        return submission(ownedComment(receipt.targetId()));
    }

    public PersonalComment mine(long id) {
        return mineValue(ownedComment(id));
    }

    private Comment ownedComment(Long id) {
        long actor = UserContext.requireUserId();
        var comment = id == null ? null : comments.get(id);
        if (comment == null || !Objects.equals(comment.getUserId(), actor) || comment.getTargetType() != 1
                || comment.getStatus() == 3 || !posts.isNormal(comment.getTargetId()))
            throw CommunityVisibility.missing();
        if (growth.link(comment.getTargetId()) != null && !growth.mayRead(comment.getTargetId(), actor, true))
            throw CommunityVisibility.missing();
        return comment;
    }

    public PersonalCommentPage mine(String cursor, int size) {
        return mine(cursor, size, "NORMAL");
    }

    public PersonalCommentPage mine(String cursor, int size, String postType) {
        CommunityPageLimits.personal(postType, size);
        long actor = UserContext.requireUserId();
        String context = "my-comments/" + actor + "/" + postType;
        Long after = CommentPosition.parseId(QueryBoundCursor.decode(cursor, context));
        var rows = comments.mine(actor, after, size + 1, postType);
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        var states = safetyStates.latestStates(4, page.stream().map(CommunityCommentMapper.PersonalRow::getId).toList());
        var targets = page.stream().filter(CommunityCommentMapper.PersonalRow::isVisibleNode)
                .map(row -> row.getComment().getTargetId()).distinct().toList();
        var visible = posts.interactionPage(targets).visibleIds();
        var items = page.stream().map(row -> {
            var comment = row.getComment();
            var review = states.get(row.getId());
            String fallback = defaultSafety(comment);
            String safety = review == null ? fallback : review.resolve(null, fallback);
            var result = submission(comment, safety, row.isVisibleNode() && visible.contains(comment.getTargetId()));
            return mineValue(comment, result, "MENTOR_QA".equals(row.getPostType()));
        }).toList();
        return new PersonalCommentPage(items, more,
                more ? QueryBoundCursor.encode(page.get(page.size() - 1).getId().toString(), context) : null);
    }

    private PersonalComment mineValue(Comment comment) {
        return mineValue(comment, submission(comment), posts.isQa(comment.getTargetId()));
    }

    private PersonalComment mineValue(Comment comment, CommentSubmission result, boolean qa) {
        return new PersonalComment(result, Objects.toString(comment.getContent(), ""),
                comment.getImageUrl(), CommunityVisibility.kind(comment, qa),
                qa && comment.getParentId() == null ? mentorAnswers.getObject().attribution(comment) : null);
    }

    private String defaultSafety(Comment comment) {
        return comment.getAuditStatus() == 1 ? "PASSED" : comment.getAuditStatus() == 2 ? "REJECTED" : "CHECKING";
    }

    private CommentSubmission submission(Comment comment) {
        String safety = safetyStates.current(4, comment.getId(), null, defaultSafety(comment));
        return submission(comment, safety, visibility.visible(comment));
    }

    private CommentSubmission submission(Comment comment, String safety, boolean visible) {
        var actions = new ArrayList<String>();
        if (comment.getStatus() != 3) actions.add("DELETE");
        if (visible) actions.add("VIEW_CONTEXT");
        var acceptedAt = PlatformTime.toApi(comment.getCreatedAt());
        PostAuthorNotice notice;
        if ("MENTOR_QUALIFICATION_CHANGED".equals(comment.getSubmissionNotice()))
            notice = new PostAuthorNotice("CHECK_REJECTED", "原导师资格或绑定已变更，该回答未能首次公开。", acceptedAt);
        else if ("QUESTION_CHANGED".equals(comment.getSubmissionNotice()))
            notice = new PostAuthorNotice("QUESTION_CHANGED", "问题内容已变更，请读取新版本后重新回答。", acceptedAt);
        else
            notice = PostAuthorNotice.forSafety(safety, comment.getStatus() == 4, acceptedAt);
        return new CommentSubmission(comment.getId(), comment.getTargetId(), comment.getParentId(), acceptedAt,
                visible ? "PUBLIC" : "PRIVATE", safety, actions, notice);
    }
}
