package cn.jualn.miniapp.module.comment.service.author;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.activity.service.interaction.ActivityInteractionSubject;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.model.CommentStatus;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.comment.service.query.CommentListQuery;
import cn.jualn.miniapp.module.comment.service.query.CommentReadProjection;
import cn.jualn.miniapp.module.comment.service.query.CommentSummary;
import cn.jualn.miniapp.module.comment.service.query.CommentQueries;
import cn.jualn.miniapp.module.comment.service.query.ReplySummary;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.media.TestMediaService;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.interaction.PublicEventInteractionSubject;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.user.model.UserBrief;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentServiceImplTest {

    @BeforeAll
    static void initMybatisMetadata() {
        var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, Comment.class);
    }

    @Mock
    private CommentMapper commentMapper;
    @Mock
    private CommentReadProjection projection;
    @Mock
    private PostPublicAccess postService;
    @Mock
    private ActivityInteractionSubject activityService;
    @Mock
    private PublicEventInteractionSubject examService;
    @Mock
    private cn.jualn.miniapp.module.user.service.profile.PublicProfiles userService;
    @Mock private UserAccountService userAccounts;
    @Mock
    private SubjectExistenceService targetValidator;
    @Mock
    private AuditReservationService auditReservationService;
    @Mock
    private InteractionCounts counts;
    @Mock
    private TestMediaService mediaService;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @ParameterizedTest
    @EnumSource(value = TargetType.class, names = {"POST", "ACTIVITY", "EXAM"})
    void acceptanceRetainsThePersistedSubjectAndReservesAudit(TargetType type) {
        UserContext.setUserId(7L);
        var targetAccess = org.mockito.Mockito.mock(CommentTargetAccess.class);
        CommentServiceImpl service = new CommentServiceImpl(new cn.jualn.miniapp.module.comment.service.mentor.PostQaCommentPolicy(new cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions(new cn.jualn.miniapp.module.post.service.mentor.UnavailableMentorQualification())), commentMapper, postService, userAccounts, targetAccess, auditReservationService, mediaService, org.mockito.Mockito.mock(cn.jualn.miniapp.module.comment.service.article.ArticleComments.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.comment.service.statistics.CommentCounters.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper.class));

        CreateCommentCommand command = new CreateCommentCommand();
        command.setTargetType(type);
        command.setTargetId(100L);
        command.setContent("hello");
        doAnswer(invocation -> {
            Comment comment = invocation.getArgument(0);
            assertEquals(type.getCode(), comment.getTargetType());
            assertEquals(100L, comment.getTargetId());
            assertEquals(CommentStatus.PENDING.getCode(), comment.getStatus());
            comment.setId(501L);
            comment.setCreatedAt(LocalDateTime.parse("2026-12-11T08:00:00"));
            return 1;
        }).when(commentMapper).insert(any(Comment.class));
        when(auditReservationService.reserveAuditLogs(any())).thenReturn(
                AuditReservationResult.builder().textAuditLogId(9L).build());

        var accepted = service.acceptComment(command);

        assertEquals(501L, accepted.id());
        assertEquals(type, accepted.targetType());
        assertEquals(100L, accepted.targetId());
        assertEquals(OffsetDateTime.parse("2026-12-11T08:00:00+08:00"), accepted.acceptedAt());
        verify(targetAccess).requireSubject(type, 100L, true);
        if (type == TargetType.POST) verify(postService).require(100L, true);
        else org.mockito.Mockito.verifyNoInteractions(postService);
        verify(commentMapper).insert(any(Comment.class));
        verify(auditReservationService).reserveAuditLogs(any());
        verify(commentMapper, never()).increaseReplyCount(anyLong());
    }

    @Test
    void pageComment_shouldReturnMappedListAndNextCursor() {
        assertCommentPage(false);
    }

    @Test
    void mentorAnswerPageUsesProjectedRowsForAttribution() {
        assertCommentPage(true);
    }

    private void assertCommentPage(boolean qa) {
        var access = new CommentTargetAccess(commentMapper, null, postService, null, null, null);
        var service = new CommentQueries(new cn.jualn.miniapp.module.comment.service.mentor.PostQaCommentPolicy(
                new cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions(
                        new cn.jualn.miniapp.module.post.service.mentor.UnavailableMentorQualification())),
                commentMapper, projection, userService, access, counts);

        var mentorAnswers = org.mockito.Mockito.mock(cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers.class);
        if (qa) {
            when(postService.require(100L, false)).thenReturn(
                    new cn.jualn.miniapp.module.post.api.PostCommentAccess(10L, "MENTOR_QA"));
            org.springframework.beans.factory.ObjectProvider<cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers> provider =
                    new org.springframework.beans.factory.support.StaticListableBeanFactory(
                            Map.of("mentorAnswers", mentorAnswers)).getBeanProvider(
                            cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers.class);
            org.springframework.test.util.ReflectionTestUtils.setField(service, "mentorAnswers", provider);
        }

        Comment first = Comment.builder().id(20L).userId(10L).targetType(TargetType.POST.getCode()).targetId(100L).status(CommentStatus.NORMAL.getCode()).build();
        Comment second = Comment.builder().id(18L).userId(11L).replyToUid(99L).targetType(TargetType.POST.getCode()).targetId(100L).status(CommentStatus.NORMAL.getCode()).build();
        when(commentMapper.selectList(any())).thenReturn(List.of(first, second));
        var preview = Comment.builder().id(31L).parentId(20L).userId(11L).replyToUid(10L).build();
        when(commentMapper.selectTopNByParentIds(List.of(20L, 18L), 2)).thenReturn(List.of(preview));
        when(projection.reply(org.mockito.ArgumentMatchers.eq(preview), any()))
                .thenReturn(ReplySummary.builder().id(31L).parentId(20L).build());
        when(counts.pageLikes(TargetType.COMMENT, List.of(20L, 18L, 31L)))
                .thenReturn(new InteractionCounts.PageLikes(Map.of(31L, 3), Map.of(31L, true)));
        when(userService.batchGetSimple(Set.of(10L, 11L))).thenReturn(Map.of(
                10L, UserBrief.builder().id(10L).nickname("u10").build(),
                11L, UserBrief.builder().id(11L).nickname("u11").build()
        ));
        when(projection.summaries(any(), any())).thenReturn(List.of(
                CommentSummary.builder().id(20L).build(),
                CommentSummary.builder().id(18L).build()
        ));

        CommentListQuery query = new CommentListQuery();
        query.setTargetType(TargetType.POST);
        query.setTargetId(100L);
        query.setPageSize(2);
        query.setLastId(30L);

        var result = service.pageComment(query);

        assertEquals(18L, result.getNextCursor());
        verify(postService).require(100L,false);
        verify(userService).batchGetSimple(Set.of(10L, 11L));
        verify(counts).pageLikes(TargetType.COMMENT, List.of(20L, 18L, 31L));
        org.mockito.Mockito.verifyNoMoreInteractions(counts);
        verify(projection).summaries(any(), any());
        if (qa) {
            verify(mentorAnswers).attribution(first);
            verify(mentorAnswers).attribution(second);
            org.mockito.Mockito.verifyNoMoreInteractions(mentorAnswers);
        }
    }

}
