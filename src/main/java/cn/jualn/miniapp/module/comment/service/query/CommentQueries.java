package cn.jualn.miniapp.module.comment.service.query;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.model.CommentStatus;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers;
import cn.jualn.miniapp.module.comment.service.mentor.PostQaCommentPolicy;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.user.model.UserBrief;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CommentQueries {
    private static final int DEFAULT_PAGE_SIZE = 20, MAX_PAGE_SIZE = 50, PREVIEW_REPLY_COUNT = 2;
    private static final Set<TargetType> ALLOWED_TARGET_TYPES = Set.of(TargetType.POST, TargetType.ACTIVITY, TargetType.EXAM);
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<MentorAnswers> mentorAnswers;
    private final PostQaCommentPolicy qaPolicy;
    private final CommentMapper commentMapper;
    private final CommentReadProjection projection;
    private final PublicProfiles userService;
    private final CommentTargetAccess targetAccess;
    private final InteractionCounts interactionCounts;

    public PageResult<CommentSummary> pageComment(CommentListQuery query) {
        assertTargetType(query.getTargetType());
        Long targetId = requireTargetId(query.getTargetId());
        var subjectAccess = targetAccess.requireSubject(query.getTargetType(), targetId, false);
        int pageSize = normalizePageSize(query.getPageSize());

        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<Comment>()
                .select(Comment::getId, Comment::getContent, Comment::getImageUrl,
                        Comment::getReplyCount, Comment::getCreatedAt, Comment::getUserId, Comment::getMentorEvidence,
                        Comment::getMentorAttribution, Comment::getQuestionVersion, Comment::getFirstPublishedAt)
                .eq(Comment::getTargetType, query.getTargetType().getCode())
                .eq(Comment::getTargetId, targetId)
                .eq(Comment::getStatus, CommentStatus.NORMAL.getCode())
                .isNull(Comment::getParentId)
                .lt(query.getLastId() != null, Comment::getId, query.getLastId())
                .orderByDesc(Comment::getId)
                .last("LIMIT " + pageSize);

        List<Comment> comments = commentMapper.selectList(wrapper);

        var rootIds = comments.stream().map(Comment::getId).toList();
        List<Comment> previews = rootIds.isEmpty() ? List.of()
                : commentMapper.selectTopNByParentIds(rootIds, PREVIEW_REPLY_COUNT);
        var nodes = new ArrayList<>(comments);
        nodes.addAll(previews);
        var context = readContext(nodes);
        var permission = qaPolicy.replyPermission(subjectAccess, UserContext.getUserId());
        boolean qa = subjectAccess != null && "MENTOR_QA".equals(subjectAccess.postType());
        var previewsByRoot = previews.stream()
                .map(reply -> preview(reply, context, permission, qa))
                .collect(Collectors.groupingBy(ReplySummary::getParentId));

        context.setPreviewRepliesMap(previewsByRoot);
        List<CommentSummary> list = projection.summaries(comments, context);
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setReplyPermission(permission);
            if (qa) {
                list.get(i).setKind("MENTOR_ANSWER");
                list.get(i).setMentorAnswer(mentorAnswers.getObject().attribution(comments.get(i)));
            }
        }

        PageResult<CommentSummary> result = PageResult.of(list, comments.size() == pageSize);
        result.setNextCursor(list.isEmpty() ? null : list.get(list.size() - 1).getId());
        return result;
    }

    public PageResult<ReplySummary> pageReply(CommentListQuery query) {
        CommentListQuery actualQuery = query == null ? new CommentListQuery() : query;
        assertTargetType(actualQuery.getTargetType());
        Long targetId = requireTargetId(actualQuery.getTargetId());
        var subjectAccess = targetAccess.requireSubject(actualQuery.getTargetType(), targetId, false);
        targetAccess.requireReplyRoot(actualQuery.getParentId(), actualQuery.getTargetType(), targetId);
        int pageSize = normalizePageSize(actualQuery.getPageSize());

        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<Comment>()
                .select(Comment::getId, Comment::getParentId, Comment::getContent,
                        Comment::getCreatedAt, Comment::getUserId, Comment::getReplyToUid, Comment::getReplyToCommentId, Comment::getMentorEvidence)
                .eq(Comment::getTargetType, actualQuery.getTargetType().getCode())
                .eq(Comment::getTargetId, targetId)
                .eq(Comment::getParentId, actualQuery.getParentId())
                .eq(Comment::getStatus, CommentStatus.NORMAL.getCode())
                .lt(actualQuery.getLastId() != null, Comment::getId, actualQuery.getLastId())
                .orderByDesc(Comment::getId)
                .last("LIMIT " + pageSize);

        List<Comment> comments = commentMapper.selectList(wrapper);

        List<ReplySummary> list = projection.replies(comments, readContext(comments));
        var permission = qaPolicy.replyPermission(subjectAccess, UserContext.getUserId());
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setReplyPermission(permission);
            if(subjectAccess!=null && "MENTOR_QA".equals(subjectAccess.postType()))list.get(i).setKind("DISCUSSION");
        }

        PageResult<ReplySummary> result = PageResult.of(list, comments.size() == pageSize);
        result.setNextCursor(list.isEmpty() ? null : list.get(list.size() - 1).getId());
        return result;
    }

    /** 同页根评论和预览回复共用一次真实主体检查及一次点赞事实聚合。 */
    private CommentReadContext readContext(List<Comment> nodes) {
        Set<Long> userIds = new HashSet<>();
        for (Comment node : nodes) {
            userIds.add(node.getUserId());
            if (node.getParentId() != null && node.getReplyToUid() != null) userIds.add(node.getReplyToUid());
        }
        Map<Long, UserBrief> profiles = userService.batchGetSimple(userIds);
        var likes = interactionCounts.pageLikes(TargetType.COMMENT, nodes.stream().map(Comment::getId).toList());
        return CommentReadContext.builder().userMap(profiles).replyUserMap(profiles)
                .likedMap(likes.liked()).likeCountMap(likes.counts()).build();
    }

    private ReplySummary preview(Comment row, CommentReadContext context, PostWritePermission permission, boolean qa) {
        var reply = projection.reply(row, context);
        reply.setReplyPermission(permission);
        if (qa) reply.setKind("DISCUSSION");
        return reply;
    }

    private Long requireTargetId(Long targetId) {
        if (targetId == null) {
            throw ContractProblemException.badRequest("targetId 不能为空");
        }
        return targetId;
    }

    private void assertTargetType(TargetType targetType) {
        if (!ALLOWED_TARGET_TYPES.contains(targetType)) {
            throw ContractProblemException.badRequest("targetType 无效");
        }
    }

    private int normalizePageSize(Integer pageSize) {
        int actual = pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
        if (actual < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(actual, MAX_PAGE_SIZE);
    }
}
