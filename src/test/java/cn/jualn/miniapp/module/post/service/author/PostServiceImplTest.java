package cn.jualn.miniapp.module.post.service.author;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.media.TestMediaService;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.model.PostDetail;
import cn.jualn.miniapp.module.post.model.PostStatus;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.service.query.PostFeedQuery;
import cn.jualn.miniapp.module.post.service.query.PostProjectionMapper;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PostServiceImplTest {

    @BeforeAll
    static void initMybatisMetadata() {
        var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, Post.class);
    }

    @Mock private cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService organization;
    @org.junit.jupiter.api.BeforeEach void organizationProjection() {
        org.mockito.Mockito.lenient().when(organization.project(any(),any())).thenReturn(new cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService.Projection(Map.of(),Map.of(),Map.of()));
    }
    @Mock
    private PostMapper postMapper;
    @Mock
    private PostProjectionMapper projections;
    @Mock
    private TestMediaService mediaService;
    @Mock
    private PublicProfiles userService;
    @Mock
    private RedisService redisService;
    @Mock
    private InteractionLikeQueries interactService;
    private final cn.jualn.miniapp.module.interact.service.count.InteractionCounts interactionCounts = org.mockito.Mockito.mock(cn.jualn.miniapp.module.interact.service.count.InteractionCounts.class);
    @Mock
    private AuditReservationService auditReservationService;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void pagePost_shouldDefaultToPublishedAndReturnCursor() {
        var service = new cn.jualn.miniapp.module.post.service.query.PostQueries(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), organization, new cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions(new cn.jualn.miniapp.module.post.service.mentor.UnavailableMentorQualification()), new cn.jualn.miniapp.module.post.service.PostCursorCodec(), postMapper, projections, mediaService, userService, interactionCounts, interactService);
        Post first = Post.builder().postType("NORMAL").id(20L).userId(7L).status(PostStatus.PUBLISHED.getCode()).auditStatus(AuditStatus.PASS.getCode()).build();
        Post second = Post.builder().postType("NORMAL").id(10L).userId(8L).status(PostStatus.PUBLISHED.getCode()).auditStatus(AuditStatus.PASS.getCode()).build();
        when(postMapper.pageOrganizedPosts(any())).thenReturn(List.of(first, second), List.of(second));
        when(userService.batchGetSimple(List.of(7L))).thenReturn(Map.of(
                7L, UserSimpleBO.builder().id(7L).nickname("u7").build()));
        when(userService.batchGetSimple(List.of(8L))).thenReturn(Map.of(
                8L, UserSimpleBO.builder().id(8L).nickname("u8").build()));
        when(mediaService.batchListSimpleAttachments(eq(TargetType.POST), any())).thenReturn(Map.of(
                20L, List.of(AttachmentSummary.builder().id(1L).targetId(20L).build()),
                10L, List.of()
        ));
        var reactions = new InteractionCounts.PageLikes(Map.of(20L, 0, 10L, 0), Map.of(20L, false, 10L, false));
        when(interactionCounts.contentPage(eq(TargetType.POST), any()))
                .thenReturn(new InteractionCounts.ContentPage(reactions, Map.of()));
        when(projections.toSummaries(eq(List.of(first)), any()))
                .thenReturn(List.of(PostSummary.builder().id(20L).build()));
        when(projections.toSummaries(eq(List.of(second)), any()))
                .thenReturn(List.of(PostSummary.builder().id(10L).build()));

        PostFeedQuery query = new PostFeedQuery();
        query.setPageSize(1);
        query.setStatus(null);
        query.setLastId(50L);

        var result = (cn.jualn.miniapp.module.post.service.query.PostFeedPage) service.pagePost(query);
        assertEquals(List.of(20L), result.getList().stream().map(PostSummary::getId).toList());
        assertEquals(Boolean.TRUE, result.getHasMore());
        assertEquals(20L, result.getNextCursor());
        org.junit.jupiter.api.Assertions.assertNotNull(result.getCursor());

        query.setLastId(null);
        query.setCursor(result.getCursor());
        var last = (cn.jualn.miniapp.module.post.service.query.PostFeedPage) service.pagePost(query);
        assertEquals(List.of(10L), last.getList().stream().map(PostSummary::getId).toList());
        assertEquals(Boolean.FALSE, last.getHasMore());
        org.junit.jupiter.api.Assertions.assertNull(last.getNextCursor());
        org.junit.jupiter.api.Assertions.assertNull(last.getCursor());
        var filters = org.mockito.ArgumentCaptor.forClass(cn.jualn.miniapp.module.post.mapper.PostPageFilter.class);
        verify(postMapper, org.mockito.Mockito.times(2)).pageOrganizedPosts(filters.capture());
        verify(interactionCounts).contentPage(TargetType.POST, java.util.Set.of(20L));
        verify(interactionCounts).contentPage(TargetType.POST, java.util.Set.of(10L));
        org.mockito.Mockito.verifyNoInteractions(interactService);
        assertEquals(List.of(50L, 20L), filters.getAllValues().stream().map(filter -> filter.lastId()).toList());
        assertEquals(List.of(2, 2), filters.getAllValues().stream().map(filter -> filter.pageSize()).toList());
    }

    @Test
    void getPostDetail_shouldLoadFreshPermissionAndDictionaryProjection() {
        var service = new cn.jualn.miniapp.module.post.service.query.PostQueries(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), organization, new cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions(new cn.jualn.miniapp.module.post.service.mentor.UnavailableMentorQualification()), new cn.jualn.miniapp.module.post.service.PostCursorCodec(), postMapper, projections, mediaService, userService, interactionCounts, interactService);
        Post post = Post.builder().postType("NORMAL").id(88L).userId(11L).status(PostStatus.PUBLISHED.getCode()).auditStatus(AuditStatus.PASS.getCode()).build();
        PostDetail detailBO = PostDetail.builder().id(88L).build();
        when(postMapper.selectOne(any())).thenReturn(post);
        when(userService.getSimpleInfo(11L)).thenReturn(UserSimpleBO.builder().id(11L).nickname("author").build());
        when(mediaService.listSimpleAttachments(TargetType.POST, 88L)).thenReturn(List.of());
        when(projections.toDetail(post)).thenReturn(detailBO);
        when(interactService.isLiked(TargetType.POST, 88L)).thenReturn(false);

        when(postMapper.communityLikeCount(88L)).thenReturn(5);
        assertEquals(5, service.getPostDetail(88L).getLikeCount());

        org.mockito.Mockito.verifyNoInteractions(redisService);
    }

    @Test
    void removePost_shouldRejectNonAuthorIncludingAdministrators() {
        UserContext.setUserId(99L);
        PostServiceImpl service = new PostServiceImpl(organization, new cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions(new cn.jualn.miniapp.module.post.service.mentor.UnavailableMentorQualification()), postMapper, mediaService, mediaService, userService, org.mockito.Mockito.mock(cn.jualn.miniapp.module.user.service.account.UserAccountService.class), redisService, auditReservationService);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"growth",org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess.class));
        when(postMapper.selectUserIdById(88L)).thenReturn(11L);

        org.junit.jupiter.api.Assertions.assertThrows(ContractProblemException.class,()->service.removePost(88L));
        verify(postMapper,org.mockito.Mockito.never()).update(any());
        org.mockito.Mockito.verifyNoInteractions(redisService);

    }

    @Test
    void createPost_shouldReturnListBOAndEnqueueBatchAudit() {
        UserContext.setUserId(7L);
        PostServiceImpl service = new PostServiceImpl(organization, new cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions(new cn.jualn.miniapp.module.post.service.mentor.UnavailableMentorQualification()), postMapper, mediaService, mediaService, userService, org.mockito.Mockito.mock(cn.jualn.miniapp.module.user.service.account.UserAccountService.class), redisService, auditReservationService);

        CreatePostCommand command = CreatePostCommand.builder()
                .title("t")
                .content("c")
                .attachmentItems(List.of(
                        AttachmentDeclaration.builder().type(MediaType.IMAGE).url("https://img/1.png").sortOrder(0).build(),
                        AttachmentDeclaration.builder().type(MediaType.IMAGE).url("https://img/2.png").sortOrder(1).build()
                ))
                .build();

        doAnswer(invocation -> {
            Post post = invocation.getArgument(0);
            post.setId(100L);
            return 1;
        }).when(postMapper).insert(any(Post.class));
        when(userService.getSimpleInfo(7L)).thenReturn(UserSimpleBO.builder().id(7L).nickname("u7").build());
        when(auditReservationService.reserveAuditLogs(any())).thenReturn(
                AuditReservationResult.builder().textAuditLogId(9L).build());

        PostSummary created = service.createPost(command);

        assertEquals(100L, created.getId());
        verify(mediaService).replaceAttachments(any());
        verify(auditReservationService).reserveAuditLogs(any());
    }
}
