package cn.jualn.miniapp.module.post.service.personal;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostDiscussionCount;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostDetail;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.mentor.MentorQuestions;
import cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import java.time.Clock;
import java.util.stream.Collectors;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Detail projection for authorized owner reads and currently visible saved posts. */
@Service
@RequiredArgsConstructor
public class PersonalPostDetails {
    private final PostMapper posts;
    private final UserAccountService accounts;
    private final Clock clock;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<MentorQuestions> mentorQuestions;
    private final PostOrganizationService organization;
    private final PostCommentPermissions permissions;
    private final MediaQueries media;
    private final PublicProfiles users;
    private final InteractionCounts interactions;

    public PostDetail representation(Post post) {
        return representations(List.of(post)).get(post.getId());
    }

    public Map<Long, PostDetail> representations(List<Post> page) {
        if (page.isEmpty()) return Map.of();
        var ids = page.stream().map(Post::getId).toList();
        var projection = organization.project(ids, page.stream().map(Post::getCategoryId)
                .filter(Objects::nonNull).distinct().toList());
        var authors = users.requireBriefs(page.stream().map(Post::getUserId).toList());
        var attachments = media.batchListSimpleAttachments(TargetType.POST, ids);
        var likes = interactions.personalPostLikes(ids);
        var now = PlatformTime.businessNow(clock);
        var visible = page.stream().filter(post -> PostPublicAccess.visible(post, now)).map(Post::getId).toList();
        Map<Long, Integer> comments = visible.isEmpty() ? Map.of() : posts.communityCommentCounts(visible)
                .stream().collect(Collectors.toMap(PostDiscussionCount::postId, PostDiscussionCount::count));
        var questions = page.stream().filter(post -> "MENTOR_QA".equals(post.getPostType())).map(Post::getId).toList();
        var summaries = questions.isEmpty() ? Map.<Long, cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Summary>of()
                : mentorQuestions.getObject().summaries(questions);
        var grants = new HashMap<String, PostWritePermission>();
        var result = new HashMap<Long, PostDetail>();
        for (Post post : page) {
            Long id = post.getId();
            var permission = grants.computeIfAbsent(post.getPostType(), type -> "MENTOR_QA".equals(type)
                    ? permissions.answer(UserContext.getUserId(), type)
                    : PostWritePermission.community(accounts.canWriteCommunityContent(UserContext.getUserId())));
            result.put(id, PostDetail.builder().id(id).postType(post.getPostType())
                    .title(post.getTitle()).content(post.getContent()).author(authors.get(post.getUserId()))
                    .attachments(attachments.getOrDefault(id, List.of()))
                    .category(post.getCategoryId() == null ? null : projection.categories().get(post.getCategoryId()))
                    .topics(projection.topics().getOrDefault(id, List.of())).qaSummary(summaries.get(id))
                    .commentPermission(permission).publishedAt(post.getPublishedAt())
                    .commentCount(comments.getOrDefault(id, 0)).viewCount(Objects.requireNonNullElse(post.getViewCount(), 0))
                    .likeCount(likes.counts().getOrDefault(id, 0)).liked(likes.liked().getOrDefault(id, false)).build());
        }
        return result;
    }
}
