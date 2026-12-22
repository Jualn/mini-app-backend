package cn.jualn.miniapp.module.post.service.query;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.interact.service.like.LikeHistoryEntry;
import cn.jualn.miniapp.module.interact.service.like.UserLikeQuery;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostDiscussionCount;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostDetail;
import cn.jualn.miniapp.module.post.model.PostStatus;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.post.service.PostCursorCodec;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.mentor.MentorQuestions;
import cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions;
import cn.jualn.miniapp.module.user.model.UserBrief;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PostQueries {
    private static final int DEFAULT_PAGE_SIZE = 20, MAX_PAGE_SIZE = 50;
    private static final long PENDING_AUDIT_VISIBLE_MINUTES = PostPublicAccess.PENDING_VISIBLE_MINUTES;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<MentorQuestions> mentorQuestions;
    private final CurrentAuthorization authorization;
    private final PostOrganizationService organization;
    private final PostCommentPermissions permissions;
    private final PostCursorCodec cursors;
    private final PostMapper postMapper;
    private final PostProjectionMapper projections;
    private final MediaQueries mediaService;
    private final PublicProfiles userService;
    private final InteractionCounts interactionCounts;
    private final InteractionLikeQueries interactionLikeQueries;

    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PageResult<PostSummary> pagePost(PostFeedQuery query) {
        PostFeedQuery actualQuery = query == null ? new PostFeedQuery() : query;
        int pageSize = normalizePageSize(actualQuery.getPageSize());

        String fingerprint = feedFingerprint(actualQuery);
        organization.validateFilter(actualQuery.getCategoryId(), actualQuery.getTopicId());
        if("MENTOR_QA".equals(actualQuery.getPostType()))mentorQuestions.getObject().requireKnownFilter(actualQuery);
        if (actualQuery.getLastId() != null && (actualQuery.getCursor() != null || !"NORMAL".equals(actualQuery.getPostType()) || actualQuery.getCategoryId() != null || actualQuery.getTopicId() != null)) {
            throw cn.jualn.miniapp.module.post.PostProblems.invalid("lastId", "INVALID_VALUE", "Use a query-bound cursor for filtered feeds");
        }
        var anchor = cursors.decode(actualQuery.getCursor(), fingerprint);
        Long originalLast = actualQuery.getLastId();
        List<Post> posts;
        try {
            if (anchor != null) {
                actualQuery.setLastId(anchor.id());
            }
            posts = postMapper.pageOrganizedPosts(new cn.jualn.miniapp.module.post.mapper.PostPageFilter(actualQuery.getPostType(), actualQuery.getCategoryId(), actualQuery.getTopicId(), actualQuery.getUserId(), actualQuery.getKeyword(), resolveListStatus(actualQuery.getStatus()), actualQuery.getLastId(), LocalDateTime.now(TimeConfig.BUSINESS_ZONE).minusMinutes(PENDING_AUDIT_VISIBLE_MINUTES), pageSize + 1,actualQuery.getAnswerState()));
        } finally {
            actualQuery.setLastId(originalLast);
        }

        boolean more = posts.size() > pageSize;
        List<Post> page = more ? posts.subList(0, pageSize) : posts;
        Long next = more ? page.get(page.size() - 1).getId() : null;
        return new cn.jualn.miniapp.module.post.service.query.PostFeedPage(
                enrichPosts(page), more, next, more ? cursors.encode(fingerprint, next, 0) : null);
    }

    public PageResult<PostSummary> pageUserLikedPosts(Long userId, Long lastLikeId, Integer pageSize) {
        return pageUserLikedPosts(userId, lastLikeId, pageSize, "NORMAL");
    }

    public PageResult<PostSummary> pageUserLikedPosts(Long userId, Long lastLikeId, Integer pageSize, String postType) {
        checkTypeFilter(postType);
        int size = normalizePageSize(pageSize);

        // 第一跳：从 likes 表分页，游标是 likeId（不是 postId）
        List<LikeHistoryEntry> likeRecords = interactionLikeQueries.pageUserLikes(
                UserLikeQuery.builder()
                        .userId(userId).pageSize(size).lastId(lastLikeId)
                        .targetType(TargetType.POST).build()
        );
        if (likeRecords.isEmpty()) {
            return PageResult.empty();
        }

        // 保留顺序：用户点赞的时间顺序
        List<Long> postIds = likeRecords.stream()
                .map(LikeHistoryEntry::getTargetId)
                .toList();

        // 第二跳：按 postId 批量查帖子
        LambdaQueryWrapper<Post> wrapper = new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getUserId, Post::getTitle,
                        Post::getContent, Post::getCommentCount, Post::getPublishedAt, Post::getPostType, Post::getCategoryId)
                .eq(!"ALL".equals(postType), Post::getPostType, postType)
                .in(Post::getId, postIds)
                .eq(Post::getStatus, PostStatus.PUBLISHED.getCode());

        applyPublicAuditVisibleCondition(wrapper);

        List<Post> posts = postMapper.selectList(wrapper);

        // 按 likeRecords 顺序排列（selectByIds 不保证顺序）
        Map<Long, Post> postMap = posts.stream()
                .collect(Collectors.toMap(Post::getId, p -> p));
        List<Post> orderedPosts = postIds.stream()
                .map(postMap::get)
                .filter(Objects::nonNull)
                .toList();

        // 复用组装逻辑
        List<PostSummary> result = enrichPosts(orderedPosts);

        // ⚠️ 游标用 likeRecord 的 id，不是 postId
        PageResult<PostSummary> pageResult = PageResult.of(result, likeRecords.size() == size);
        pageResult.setNextCursor(likeRecords.get(likeRecords.size() - 1).getId());
        return pageResult;
    }

    public PageResult<PostSummary> searchPosts(String keyword, Long lastId, Integer pageSize) {
        PostFeedQuery query = new PostFeedQuery();
        query.setKeyword(keyword);
        query.setLastId(lastId);
        query.setPageSize(pageSize);
        query.setStatus(PostStatus.PUBLISHED.getCode());
        return pagePost(query);
    }

    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PostDetail getPostDetail(Long postId) {
        if (postId == null) {
            throw ContractProblemException.badRequest("postId 不能为空");
        }

        Post post = requireExistingPost(postId);

        UserBrief author = userService.getSimpleInfo(post.getUserId());
        PostDetail postDetail = projections.toDetail(post);
        postDetail.setAuthor(author);
        postDetail.setAttachments(mediaService.listSimpleAttachments(TargetType.POST, postId));
        var projection = organization.project(List.of(postId), post.getCategoryId() == null ? List.of() : List.of(post.getCategoryId()));
        postDetail.setCategory(post.getCategoryId() == null ? null : projection.categories().get(post.getCategoryId()));
        postDetail.setTopics(projection.topics().getOrDefault(postId, List.of()));
        postDetail.setCommentPermission(permissions.answer(UserContext.getUserId(), post.getPostType()));
        if("MENTOR_QA".equals(post.getPostType()))postDetail.setQaSummary(mentorQuestions.getObject().summary(postId));
        postDetail.setLikeCount(postMapper.communityLikeCount(postId));
        postDetail.setLiked(interactionLikeQueries.isLiked(TargetType.POST, postId));
        if("NORMAL".equals(post.getPostType())) postDetail.setCommentCount(postMapper.communityCommentCounts(List.of(postId)).stream().findFirst().map(PostDiscussionCount::count).orElse(0));
        return postDetail;
    }

    private void applyPublicAuditVisibleCondition(LambdaQueryWrapper<Post> wrapper) {
        PostPublicAccess.publicAuditCondition(wrapper);
    }

    private List<PostSummary> enrichPosts(List<Post> posts) {
        Set<Long> postIds = posts.stream().map(Post::getId).collect(Collectors.toSet());

        Map<Long, UserBrief> userMap = userService.batchGetSimple(
                posts.stream().map(Post::getUserId).toList());
        Map<Long, List<AttachmentSummary>> attachmentMap =
                mediaService.batchListSimpleAttachments(TargetType.POST, postIds);
        var interactions = interactionCounts.contentPage(TargetType.POST, postIds);

        PostListContext context = PostListContext.builder()
                .userMap(userMap).likedMap(interactions.likes().liked())
                .likeCountMap(interactions.likes().counts()).viewCountMap(interactions.views())
                .attachmentMap(attachmentMap).build();
        var result = projections.toSummaries(posts, context);
        enrichOrganization(posts, result);
        var normalIds=posts.stream().filter(p->"NORMAL".equals(p.getPostType())).map(Post::getId).toList();
        if(!normalIds.isEmpty()) {var counts=postMapper.communityCommentCounts(normalIds).stream().collect(Collectors.toMap(PostDiscussionCount::postId,PostDiscussionCount::count));for(var item:result)if("NORMAL".equals(item.getPostType()))item.setCommentCount(counts.getOrDefault(item.getId(),0));}
        return result;
    }

    private void checkTypeFilter(String type) {
        if (type == null || !Set.of("NORMAL", "MENTOR_QA", "ALL").contains(type)) {
            throw PostProblems.invalid("postType", "INVALID_VALUE", "Unsupported type filter");
        }
    }

    private String feedFingerprint(PostFeedQuery q) {
        checkTypeFilter(q.getPostType());
        if(q.getAnswerState()!=null && (!"MENTOR_QA".equals(q.getPostType()) || !Set.of("ALL","ANSWERED","UNANSWERED").contains(q.getAnswerState())))throw PostProblems.invalid("answerState","INVALID_VALUE","Answer filtering requires an explicit mentor question type");
        if (q.getStatus() != null && (q.getStatus() < 0 || q.getStatus() > 4)) {
            throw PostProblems.invalid("status", "INVALID_VALUE", "Unsupported status");
        }
        // Length-prefixed keyword prevents separator collisions with other predicates.
        String keyword = q.getKeyword() == null ? "" : q.getKeyword();
        return "feed:"+Objects.toString(q.getAnswerState(),"ALL")+":" + q.getPostType() + ":" + q.getCategoryId() + ":" + q.getTopicId() + ":" + q.getUserId() + ":" + resolveListStatus(q.getStatus()) + ":" + keyword.length() + ":" + keyword;
    }

    private void enrichOrganization(List<Post> posts, List<PostSummary> rows) {
        var projection = organization.project(posts.stream().map(Post::getId).toList(), posts.stream().map(Post::getCategoryId).filter(Objects::nonNull).collect(Collectors.toSet()));
        var questions = posts.stream().filter(post -> "MENTOR_QA".equals(post.getPostType())).map(Post::getId).toList();
        var summaries = questions.isEmpty() ? Map.<Long, cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Summary>of()
                : mentorQuestions.getObject().summaries(questions);
        Map<String, PostWritePermission> permissionMap = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            var post = posts.get(i);
            row.setPostType(post.getPostType());
            row.setQaSummary(summaries.get(post.getId()));
            row.setCategory(post.getCategoryId() == null ? null : projection.categories().get(post.getCategoryId()));
            row.setTopics(projection.topics().getOrDefault(post.getId(), List.of()));
            row.setCommentPermission(permissionMap.computeIfAbsent(post.getPostType(), type -> permissions.answer(UserContext.getUserId(), type)));
        }
    }

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }

    private int normalizePageSize(Integer pageSize) {
        int actualPageSize = pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
        if (actualPageSize < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(actualPageSize, MAX_PAGE_SIZE);
    }

    private Integer resolveListStatus(Integer requestedStatus) {
        if (requestedStatus == null) {
            return PostStatus.PUBLISHED.getCode();
        }
        if (requestedStatus.equals(PostStatus.PUBLISHED.getCode())) {
            return requestedStatus;
        }
        requireOperatorOrAdmin();
        return requestedStatus;
    }

    private void requireOperatorOrAdmin() {
        throw ContractProblemException.forbidden("无权限访问");
    }

    private Post requireExistingPost(Long postId) {
        if (postId == null) {
            throw ContractProblemException.badRequest("postId 不能为空");
        }

        LambdaQueryWrapper<Post> wrapper = new LambdaQueryWrapper<Post>()
                .select(Post::getId, Post::getUserId, Post::getTitle, Post::getContent,
                        Post::getViewCount, Post::getLikeCount, Post::getCommentCount,
                        Post::getPublishedAt, Post::getAuditStatus, Post::getPostType, Post::getCategoryId)
                .eq(Post::getStatus, PostStatus.PUBLISHED.getCode())
                .eq(Post::getId, postId);

        applyPublicAuditVisibleCondition(wrapper);

        Post post = postMapper.selectOne(wrapper);

        if (post == null) {
            throw ContractProblemException.notFound("帖子不存在");
        }

        return post;
    }
}
