package cn.jualn.miniapp.module.post.service.personal;

import cn.jualn.miniapp.common.constant.UserContext;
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
import java.time.Clock;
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
    private final cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries likes;

    public PostDetail representation(Post p) {
        var projection = organization.project(List.of(p.getId()), p.getCategoryId() == null ? List.of() : List.of(p.getCategoryId()));
        return PostDetail.builder().id(p.getId()).postType(p.getPostType()).title(p.getTitle()).content(p.getContent())
                .author(users.getSimpleInfo(p.getUserId())).attachments(media.listSimpleAttachments(TargetType.POST,p.getId()))
                .category(p.getCategoryId()==null?null:projection.categories().get(p.getCategoryId())).topics(projection.topics().getOrDefault(p.getId(),List.of()))
                .qaSummary("MENTOR_QA".equals(p.getPostType())?mentorQuestions.getObject().summary(p.getId()):null)
                .commentPermission("MENTOR_QA".equals(p.getPostType())
                        ? permissions.answer(UserContext.getUserId(), p.getPostType())
                        : PostWritePermission.community(accounts.canWriteCommunityContent(UserContext.getUserId())))
                .publishedAt(p.getPublishedAt())
                .commentCount(PostPublicAccess.visible(p,PlatformTime.businessNow(clock))?posts.communityCommentCounts(List.of(p.getId())).stream().findFirst().map(PostDiscussionCount::count).orElse(0):0).viewCount(Objects.requireNonNullElse(p.getViewCount(),0))
                .likeCount(posts.communityLikeCount(p.getId())).liked(likes.ownPostLike(p.getId())).build();
    }

}
