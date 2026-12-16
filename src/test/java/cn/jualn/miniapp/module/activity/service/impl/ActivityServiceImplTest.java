package cn.jualn.miniapp.module.activity.service.impl;

import cn.jualn.miniapp.module.activity.service.ActivityTestServices;
import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.module.activity.model.ActivityStatus;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.activity.model.query.ActivityCreateBO;
import cn.jualn.miniapp.module.activity.model.query.ActivityDetailBO;
import cn.jualn.miniapp.module.activity.model.query.ActivityUpdateBO;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityPageBO;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityListBO;
import cn.jualn.miniapp.module.activity.model.management.AdminActivityQueryBO;
import cn.jualn.miniapp.module.activity.web.management.AdminActivityPageQuery;
import cn.jualn.miniapp.module.activity.web.management.AdminActivityConverter;
import cn.jualn.miniapp.module.activity.service.query.ActivityReadModelMapper;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.AdminActivityListRow;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import cn.jualn.miniapp.module.activity.web.query.ActivityDetailVO;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.TestMediaService;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import jakarta.validation.Validation;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActivityServiceImplTest {

    @Test
    void adminPageQuery_shouldAcceptCanonicalSortAndRejectLegacySort() {
        var validator = Validation.buildDefaultValidatorFactory().getValidator();
        var query = new AdminActivityPageQuery();
        query.setSort("-updatedAt");
        assertTrue(validator.validate(query).isEmpty());

        query.setSort("latest");
        assertFalse(validator.validate(query).isEmpty());
    }

    @Test
    void adminPageConverter_shouldExposeCanonicalPageShape() {
        var updatedAt = LocalDateTime.of(2026, 9, 14, 0, 30);
        var page = AdminActivityPageBO.builder()
                .items(List.of(AdminActivityListBO.builder()
                        .id(7L).title("活动").publishStatus(1).lifecycleStatus(0)
                        .updatedAt(updatedAt).build()))
                .page(2).pageSize(20).totalItems(21L).build();

        var result = new AdminActivityConverter().toPageVO(page);

        assertEquals(2, result.getPage());
        assertEquals(20, result.getPageSize());
        assertEquals(21L, result.getTotalItems());
        assertEquals("7", result.getItems().get(0).getActivityId());
        assertEquals("PUBLISHED", result.getItems().get(0).getPublishStatus());
        assertEquals("ACTIVE", result.getItems().get(0).getLifecycleStatus());
        assertEquals(updatedAt.atZone(java.time.ZoneId.of("Asia/Shanghai")).toOffsetDateTime(), result.getItems().get(0).getUpdatedAt());
    }

    @Test
    void adminDetailConverter_shouldAlwaysExposeDraftCollections() {
        var value = cn.jualn.miniapp.module.activity.model.management.AdminActivityDetailBO.builder()
                .id(7L).title("活动").publishStatus(0).lifecycleStatus(0)
                .createdAt(LocalDateTime.of(2026, 9, 14, 0, 30))
                .updatedAt(LocalDateTime.of(2026, 9, 14, 0, 31))
                .build();

        var result = new AdminActivityConverter().toDetailVO(value);

        assertEquals("7", result.activityId());
        assertEquals("DRAFT", result.publishStatus());
        assertEquals(List.of(), result.draft().getAttachments());
        assertEquals(List.of(), result.draft().getTimeline());
        assertEquals(List.of(), result.draft().getSections());
        assertEquals(List.of(), result.draft().getActions());
    }

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Activity.class);
    }

    @Mock
    private ActivityMapper activityMapper;
    @Mock
    private ActivityReadModelMapper activityConverter;
    @Mock
    private ActivityEnrollmentService activityEnrollmentService;
    @Mock
    private TestMediaService mediaService;
    @Mock
    private PublicProfiles userService;
    @Mock
    private TimelineService timelineService;
    @Mock
    private RedisService redisService;
    @Mock
    private InteractionLikeQueries interactService;
    @Mock
    private NotifyService notifyService;
    @Mock
    private AuditReservationService auditReservationService;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void publishedUpdateFreezesTimeAndLocationBeforeLaterSubjectChanges() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        var previous = Activity.builder().id(102L).publishStatus(1).lifecycleStatus(0).participantMode(1).location("old room").build();
        var saved = Activity.builder().id(102L).publishStatus(1).lifecycleStatus(0).contractVersion(2L)
                .title("frozen title").summary("summary").organizer("org").audienceSummary("all")
                .category(0).audienceDepartmentIds("[]").participantMode(1).registrationMode(1).location("new room").build();
        var oldNode = cn.jualn.miniapp.module.timeline.bo.TimelineFactBO.builder().id(10L).nodeType("ACTIVITY_START")
                .label("start").startPrecision(2).startTime(LocalDateTime.of(2030, 1, 1, 15, 0)).build();
        var newNode = cn.jualn.miniapp.module.timeline.bo.TimelineFactBO.builder().id(10L).nodeType("ACTIVITY_START")
                .label("start").startPrecision(2).startTime(LocalDateTime.of(2030, 1, 1, 17, 0)).build();
        when(activityMapper.selectForUpdate(102L)).thenReturn(previous, saved);
        when(activityMapper.update(org.mockito.ArgumentMatchers.<Activity>isNull(), any(com.baomidou.mybatisplus.core.conditions.Wrapper.class))).thenReturn(1);
        when(timelineService.listTimelinesByTarget(TargetType.ACTIVITY, 102L)).thenReturn(List.of(oldNode), List.of(oldNode), List.of(newNode));
        service.drafts().updateAdminActivity(cn.jualn.miniapp.module.activity.model.management.ActivityDraftCommand.builder()
                .id(102L).operatorId(9L).title("frozen title").location("new room").build());
        var snapshot = org.mockito.ArgumentCaptor.forClass(cn.jualn.miniapp.module.notify.model.NotificationContent.Snapshot.class);
        verify(notifyService).enqueueBusinessNotification(org.mockito.ArgumentMatchers.eq(TargetType.ACTIVITY), org.mockito.ArgumentMatchers.eq(102L),
                org.mockito.ArgumentMatchers.eq("activity:102:time:v2"), org.mockito.ArgumentMatchers.eq(NotifyType.ACTIVITY_TIME_CHANGED),
                org.mockito.ArgumentMatchers.eq("SUBSCRIBERS_OR_REGISTERED_USERS"), any(), any(), snapshot.capture());
        newNode.setStartTime(LocalDateTime.of(2030, 1, 1, 19, 0)); saved.setTitle("changed later");
        assertTrue(snapshot.getValue().presentation().changes().get(0).before().contains("15:00"));
        assertTrue(snapshot.getValue().presentation().changes().get(0).after().contains("17:00"));
        assertEquals("frozen title", snapshot.getValue().presentation().context());
        assertEquals("frozen title", snapshot.getValue().presentation().subjectTitle());
        var location = org.mockito.ArgumentCaptor.forClass(cn.jualn.miniapp.module.notify.model.NotificationContent.Snapshot.class);
        verify(notifyService).enqueueBusinessNotification(org.mockito.ArgumentMatchers.eq(TargetType.ACTIVITY), org.mockito.ArgumentMatchers.eq(102L),
                any(), org.mockito.ArgumentMatchers.eq(NotifyType.ACTIVITY_LOCATION_CHANGED), any(), any(), any(), location.capture());
        assertEquals("old room", location.getValue().presentation().changes().get(0).before());
        assertEquals("new room", location.getValue().presentation().changes().get(0).after());
    }

    @Test
    void createActivity_shouldRejectLegacyWrite() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        assertThrows(ContractProblemException.class, () -> service.legacy().createActivity(null));
        org.mockito.Mockito.verifyNoInteractions(activityMapper, mediaService, notifyService);
    }

    @Test
    void getActivityDetail_shouldLoadAndEnrichWhenCacheMiss() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        Activity activity = Activity.builder().id(5L).userId(11L).publishStatus(1).lifecycleStatus(0).build();
        ActivityDetailBO detailBO = ActivityDetailBO.builder().id(5L).userId(11L).build();

        when(redisService.get(RedisKeyConstant.activityDetail(5L), ActivityDetailBO.class)).thenReturn(null);
        when(activityMapper.selectByIdNotDeleted(5L)).thenReturn(activity);
        when(activityConverter.toDetailBO(activity)).thenReturn(detailBO);
        when(userService.getSimpleInfo(11L)).thenReturn(UserSimpleBO.builder().id(11L).nickname("author").build());
        when(mediaService.listAttachments(TargetType.ACTIVITY, 5L)).thenReturn(List.of());
        when(timelineService.listTimelinesByTarget(TargetType.ACTIVITY, 5L)).thenReturn(List.of());
        when(interactService.isLiked(TargetType.ACTIVITY, 5L)).thenReturn(true);
        when(activityMapper.countLikes(5L)).thenReturn(6, 7);
        when(activityEnrollmentService.isEnrolled(5L)).thenReturn(false);

        ActivityDetailBO result = service.queries().getActivityDetail(5L);

        assertTrue(result.getLiked());
        assertFalse(result.getEnrolled());
        verify(redisService).set(RedisKeyConstant.activityDetail(5L), detailBO, RedisKeyConstant.ACTIVITY_DETAIL_TTL);
        assertEquals(6, result.getLikeCount());
        when(redisService.get(RedisKeyConstant.activityDetail(5L), ActivityDetailBO.class))
                .thenReturn(ActivityDetailBO.builder().id(5L).likeCount(99).build());
        assertEquals(7, service.queries().getActivityDetail(5L).getLikeCount());
    }

    @Test
    void increaseCommentCount_shouldUpdateDbAndEvictDetailCache() {
        var subject = new cn.jualn.miniapp.module.activity.service.interaction.ActivityInteractionSubject(activityMapper, redisService);
        subject.commentApproved(88L);

        verify(activityMapper).increaseCommentCount(88L);
        verify(redisService).delete(RedisKeyConstant.activityDetail(88L));
    }

    @Test
    void updateActivity_shouldRejectLegacyOwnerWrite() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        assertThrows(ContractProblemException.class, () -> service.legacy().updateActivity(null));
        org.mockito.Mockito.verifyNoInteractions(activityMapper, mediaService, notifyService);
    }

    @Test
    void updateActivity_shouldThrowWhenUserIsNotOwner() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        assertThrows(ContractProblemException.class, () -> service.legacy().updateActivity(null));
        org.mockito.Mockito.verifyNoInteractions(activityMapper, mediaService, notifyService);
    }

    @Test
    void removeActivity_shouldRejectLegacyAdminWrite() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        assertThrows(ContractProblemException.class, () -> service.legacy().removeActivity(1L));
        org.mockito.Mockito.verifyNoInteractions(activityMapper, mediaService, notifyService);
    }

    @Test
    void removeActivity_shouldThrowWhenUserIsNotOwner() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        assertThrows(ContractProblemException.class, () -> service.legacy().removeActivity(1L));
        org.mockito.Mockito.verifyNoInteractions(activityMapper, mediaService, notifyService);
    }

    @Test
    void pageAdminActivities_shouldReturnCanonicalPageAndTotal() {
        cn.jualn.miniapp.security.AdminContextFixture.open(9L);
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        AdminActivityListRow row = new AdminActivityListRow();
        row.setId(101L);
        row.setCategory(0);
        row.setPublishStatus(1);
        row.setLifecycleStatus(0);

        var scope = new cn.jualn.miniapp.module.activity.model.ActivityAdminScope(true, java.util.Map.of());
        when(activityMapper.selectAdminActivityPage(scope, false, 1, 0, null, null, 20, 20))
                .thenReturn(List.of(row));
        when(activityMapper.countAdminActivities(scope, false, 1, 0, null, null)).thenReturn(41L);

        AdminActivityPageBO result = service.adminQueries().pageAdminActivities(AdminActivityQueryBO.builder()
                .publishStatus(1)
                .lifecycleStatus(0)
                .sort("-updatedAt")
                .page(2)
                .pageSize(20)
                .build());

        assertEquals(2, result.getPage());
        assertEquals(20, result.getPageSize());
        assertEquals(41L, result.getTotalItems());
        assertEquals(101L, result.getItems().get(0).getId());
    }

    @Test
    void submitAdminActivityReview_shouldRejectRetiredReview() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        assertThrows(ContractProblemException.class, () -> service.reviews().submitAdminActivityReview(1L, 9L));
        org.mockito.Mockito.verifyNoInteractions(activityMapper, mediaService, notifyService);
    }

    @Test
    void cancelAdminActivity_shouldCancelPendingNotificationPlans() {
        ActivityTestServices service = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class), activityMapper, activityConverter, activityEnrollmentService,
                mediaService,
                mediaService, userService, timelineService, redisService, interactService, notifyService, new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()), new cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService.class));
        service.managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        when(activityMapper.selectForUpdate(102L)).thenReturn(Activity.builder()
                .id(102L)
                .title("迎新活动")
                .publishStatus(1)
                .lifecycleStatus(0)
                .build());
        when(activityMapper.cancelAdminActivity(102L, "场地不可用")).thenReturn(1);

        service.lifecycle().cancelAdminActivity(102L, 9L, "场地不可用");

        verify(notifyService).cancelActivityPlans(102L);
        var snapshot = org.mockito.ArgumentCaptor.forClass(cn.jualn.miniapp.module.notify.model.NotificationContent.Snapshot.class);
        verify(notifyService).enqueueBusinessNotification(org.mockito.ArgumentMatchers.eq(TargetType.ACTIVITY), org.mockito.ArgumentMatchers.eq(102L),
                org.mockito.ArgumentMatchers.eq("activity:102:cancel:v2"), org.mockito.ArgumentMatchers.eq(NotifyType.ACTIVITY_CANCELLED),
                org.mockito.ArgumentMatchers.eq("SUBSCRIBERS_OR_REGISTERED_USERS"), org.mockito.ArgumentMatchers.eq("活动已取消"),
                org.mockito.ArgumentMatchers.eq("活动「迎新活动」已取消：场地不可用"), snapshot.capture());
        assertEquals("迎新活动", snapshot.getValue().presentation().subjectTitle());
        verify(redisService).delete(RedisKeyConstant.activityDetail(102L));
    }


    @org.junit.jupiter.api.AfterEach void clearAdminContext(){cn.jualn.miniapp.security.AdminContextFixture.close();}
}
