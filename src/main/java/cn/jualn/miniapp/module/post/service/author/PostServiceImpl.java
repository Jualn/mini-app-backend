package cn.jualn.miniapp.module.post.service.author;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.api.ReserveAuditCommand;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.attachment.ReplaceAttachments;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostStatus;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class PostServiceImpl implements PostService {
    private final cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService organization;
    private final cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions permissions;
    private final PostMapper postMapper;
    private final MediaService mediaService;
    private final cn.jualn.miniapp.module.media.api.MediaQueries mediaQueries;
    private final PublicProfiles userService;
    private final UserAccountService userAccounts;
    private final RedisService redisService;
    private final AuditReservationService auditReservationService;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<cn.jualn.miniapp.module.audit.service.safety.ContentSafetyInvalidation> safetyReviews;
    @org.springframework.beans.factory.annotation.Autowired private cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess growth;

    @Transactional(rollbackFor = Exception.class)
    public PostSummary createPost(CreatePostCommand command) {
        if (command == null) {
            throw ContractProblemException.badRequest("请求参数不能为空");
        }

        Long userId = requireUserId();
        userAccounts.lockCommunityWriter(userId);
        long start = System.currentTimeMillis();
        log.debug("[PostService.createPost][开始] userId={}", userId);

        PostContentRules.validateCreation(command);
        var topicIds = command.getTopicIds() == null ? List.<Long>of() : command.getTopicIds();
        organization.validateReferences(command.getPostType().name(), command.getCategoryId(), topicIds);
        var acceptedAt=LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        boolean manual = cn.jualn.miniapp.common.web.MobileWebRequest.active();
        Post post = Post.builder()
                .postType(command.getPostType().name()).categoryId(command.getCategoryId()).revision(0L).auditRevision(0L)
                .questionVersion(command.getPostType()==cn.jualn.miniapp.module.post.model.PostType.MENTOR_QA?java.util.UUID.randomUUID().toString():null).questionContentLocked(false)
                .communityVersion(true).adminHidden(false)
                .acceptedAt(acceptedAt)
                .temporaryVisibleUntil(manual ? null : acceptedAt.plusMinutes(PostPublicAccess.PENDING_VISIBLE_MINUTES))
                .userId(userId)
                .title(command.getTitle())
                .content(command.getContent())
                // 乐观发布：创建后先可见
                .status(manual ? PostStatus.AUDITING.getCode() : PostStatus.PUBLISHED.getCode())
                // 默认先置为 PENDING，后面根据是否真的有审核任务修正
                .auditStatus(AuditStatus.PENDING.getCode())
                .publishedAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE))
                .build();

        postMapper.insert(post);
        organization.replaceTopics(post.getId(), topicIds);

        if (!CollectionUtils.isEmpty(command.getAttachmentItems())) {
            var mediaCommand=ReplaceAttachments.builder().targetType(TargetType.POST)
                    .targetId(post.getId()).attachments(command.getAttachmentItems()).build();
            mediaService.replaceAttachments(mediaCommand);
            command.setAttachmentItems(mediaCommand.getAttachments());
        }

        AuditReservationResult reserveResult = auditReservationService.reserveAuditLogs(
                ReserveAuditCommand.builder()
                        .auditScene(AuditScene.POST)
                        .manualOnly(manual)
                        .targetId(post.getId())
                        .textContent((post.getTitle()==null?"":post.getTitle()+"\n")+post.getContent())
                        .mediaItems(buildAuditReserveMediaItems(command.getAttachmentItems()))
                        .build()
        );

        if (!reserveResult.hasAuditTask()) {
            postMapper.update(
                    new LambdaUpdateWrapper<Post>()
                            .set(Post::getAuditStatus, AuditStatus.PASS.getCode())
                            .eq(Post::getId, post.getId())
            );
        }

        UserSimpleBO author = userService.getSimpleInfo(userId);
        List<AttachmentSummary> attachments =
                mediaQueries.listSimpleAttachments(TargetType.POST,post.getId());

        log.debug("[PostService.createPost][完成] userId={}, postId={}, costMs={}",
                userId, post.getId(), System.currentTimeMillis() - start);

        var created = PostSummary.builder()
                .id(post.getId())
                .title(post.getTitle())
                .content(post.getContent())
                .likeCount(0)
                .commentCount(0)
                .viewCount(0)
                .publishedAt(post.getPublishedAt())
                .author(author)
                .attachments(attachments)
                .liked(false).postType(post.getPostType())
                .build();
        enrichOrganization(List.of(post), List.of(created));
        return created;
    }

    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void removePost(Long postId) {
        Long operatorId = requireUserId();
        if(growth.link(postId)!=null)growth.guard(operatorId);
        Long postAuthorId = postMapper.selectUserIdById(postId);
        if (postAuthorId == null) {
            throw ContractProblemException.notFound("帖子不存在");
        }
        if (!Objects.equals(operatorId,postAuthorId)) throw ContractProblemException.notFound("帖子不存在");
        var locked=postMapper.lockPost(postId);
        if(growth.link(postId)!=null)growth.original(locked,operatorId,false);

        postMapper.update(
                new LambdaUpdateWrapper<Post>()
                        .set(Post::getStatus, PostStatus.DELETED.getCode())
                        .set(Post::getDeletedAt, LocalDateTime.now(TimeConfig.BUSINESS_ZONE))
                        .eq(Post::getId, postId)
        );
        safetyReviews.getObject().invalidateTarget(1,postId,"target-deleted");
        redisService.delete(buildPostDetailCacheKey(postId));
        log.info("[PostService.removePost][完成] operatorId={}, postId={}", operatorId, postId);
    }

    private List<ReserveAuditCommand.MediaItem> buildAuditReserveMediaItems(List<AttachmentDeclaration> attachmentItems) {
        if (CollectionUtils.isEmpty(attachmentItems)) {
            return List.of();
        }

        return attachmentItems.stream()
                .filter(Objects::nonNull)
                .filter(item -> StringUtils.hasText(item.getUrl()))
                .map(item -> ReserveAuditCommand.MediaItem.builder()
                        .mediaType(item.getType())
                        .mediaUrl(item.getUrl())
                        .build())
                .toList();
    }

    private void enrichOrganization(List<Post> posts,List<PostSummary> rows) {
        var projection=organization.project(posts.stream().map(Post::getId).toList(),posts.stream().map(Post::getCategoryId).filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<String,cn.jualn.miniapp.module.post.model.PostWritePermission> permissionMap=new HashMap<>();
        for(int i=0;i<rows.size();i++) {
            var row=rows.get(i); var post=posts.get(i);
            row.setPostType(post.getPostType()); row.setCategory(post.getCategoryId()==null?null:projection.categories().get(post.getCategoryId()));
            row.setTopics(projection.topics().getOrDefault(post.getId(),List.of()));
            row.setCommentPermission(permissionMap.computeIfAbsent(post.getPostType(),type->"MENTOR_QA".equals(type)?cn.jualn.miniapp.module.post.model.PostWritePermission.blocked():permissions.answer(UserContext.getUserId(),type)));
        }
    }

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }

    private String buildPostDetailCacheKey(Long postId) {
        return RedisKeyConstant.postDetail(postId);
    }
}
