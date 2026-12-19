package cn.jualn.miniapp.module.publicevent.service.query;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.eventcontent.service.EventContactCodec;
import cn.jualn.miniapp.module.eventcontent.service.EventContentService;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.media.TestMediaService;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.model.PublicEventSummary;
import cn.jualn.miniapp.module.publicevent.service.PublicEventTestServices;
import cn.jualn.miniapp.module.publicevent.service.management.SavePublicEventDraftCommand;
import cn.jualn.miniapp.module.publicevent.service.projection.PublicEventProjection;
import cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventSubscriptionService;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicEventServiceImplTest {

    @Mock
    private PublicEventMapper examInfoMapper;
    @Mock
    private PublicEventProjection examConverter;
    @Mock
    private TestMediaService mediaService;
    @Mock
    private TimelineService timelineService;
    @Mock
    private RedisService redisService;
    @Mock
    private InteractionLikeQueries interactService;
    @Mock
    private PublicEventSubscriptionService examSubscriptionService;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test void replacementFreezesPublicEventChangesBeforeSubjectChangesAgain() {
        var notifications = org.mockito.Mockito.mock(NotifyService.class);
        var service = new PublicEventTestServices(org.mockito.Mockito.mock(CurrentAuthorization.class), org.mockito.Mockito.mock(EventContentService.class),
                examInfoMapper, examConverter, mediaService, mediaService, timelineService,
                redisService, interactService, examSubscriptionService, notifications,
                new EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()));
        service.managementAudit(org.mockito.Mockito.mock(AdminAuditJournal.class));
        var current = PublicEvent.builder().id(88L).contractVersion(1L).publishStatus(1).lifecycleStatus(0).build();
        var saved = PublicEvent.builder().id(88L).contractVersion(2L).publishStatus(1).lifecycleStatus(0)
                .title("frozen event").summary("summary").eventType(1).sourceName("source").sourceUrl("https://example.com").build();
        var before = TimelineFact.builder().id(12L).nodeType("PUBLIC_EVENT_START")
                .label("start").startPrecision(2).startTime(LocalDateTime.of(2030, 1, 1, 15, 0)).location("old place").build();
        var after = TimelineFact.builder().id(12L).nodeType("PUBLIC_EVENT_START")
                .label("start").startPrecision(2).startTime(LocalDateTime.of(2030, 1, 1, 17, 0)).location("new place").build();
        when(examInfoMapper.selectForUpdate(88L)).thenReturn(current, saved);
        when(examConverter.toOperationsEntity(any())).thenReturn(saved);
        when(examInfoMapper.saveOperationsFields(saved)).thenReturn(1);
        when(examConverter.toDetail(saved)).thenReturn(PublicEventDetail.builder().id(88L).build());
        when(timelineService.listTimelinesByTarget(TargetType.EXAM, 88L)).thenReturn(List.of(before), List.of(after));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.drafts().replaceAdminPublicEvent(SavePublicEventDraftCommand.builder()
                    .id(88L).operatorId(9L).canonicalFullReplacement(true).title("frozen event").contactsJson("[]")
                    .timeline(List.of()).sections(List.of()).actions(List.of()).attachmentLinks(List.of()).build(),
                    StrongEtag.of("public-event", 88L, 1L));
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
        var time = org.mockito.ArgumentCaptor.forClass(NotificationContent.Snapshot.class);
        var location = org.mockito.ArgumentCaptor.forClass(NotificationContent.Snapshot.class);
        verify(notifications).enqueueBusinessNotification(org.mockito.ArgumentMatchers.eq(TargetType.EXAM), org.mockito.ArgumentMatchers.eq(88L),
                any(), org.mockito.ArgumentMatchers.eq(NotifyType.PUBLIC_EVENT_TIME_CHANGED),
                org.mockito.ArgumentMatchers.eq("SUBSCRIBERS"), any(), any(), time.capture());
        verify(notifications).enqueueBusinessNotification(org.mockito.ArgumentMatchers.eq(TargetType.EXAM), org.mockito.ArgumentMatchers.eq(88L),
                any(), org.mockito.ArgumentMatchers.eq(NotifyType.PUBLIC_EVENT_LOCATION_CHANGED),
                org.mockito.ArgumentMatchers.eq("SUBSCRIBERS"), any(), any(), location.capture());
        after.setLocation("third place"); saved.setTitle("changed later");
        org.junit.jupiter.api.Assertions.assertTrue(time.getValue().presentation().changes().get(0).before().contains("15:00"));
        org.junit.jupiter.api.Assertions.assertTrue(time.getValue().presentation().changes().get(0).after().contains("17:00"));
        assertEquals("old place", location.getValue().presentation().changes().get(0).before());
        assertEquals("new place", location.getValue().presentation().changes().get(0).after());
        assertEquals("frozen event", time.getValue().presentation().context());
        assertEquals("frozen event", time.getValue().presentation().subjectTitle());
    }

    @Test
    void pageExam_shouldDefaultToPublishedAndSetNextCursor() {
        PublicEventTestServices service = new PublicEventTestServices(org.mockito.Mockito.mock(CurrentAuthorization.class),
                org.mockito.Mockito.mock(EventContentService.class),
                examInfoMapper, examConverter, mediaService, mediaService, timelineService, redisService, interactService, examSubscriptionService, org.mockito.Mockito.mock(NotifyService.class), new EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()));
        service.managementAudit(org.mockito.Mockito.mock(AdminAuditJournal.class));

        PublicEvent first = PublicEvent.builder().id(10L).userId(7L).publishStatus(1).build();
        PublicEvent second = PublicEvent.builder().id(9L).userId(8L).publishStatus(1).build();
        when(examInfoMapper.selectPageExams(null, null, null, 50L, 2)).thenReturn(List.of(first, second));
        when(examConverter.toSummaries(List.of(first))).thenReturn(List.of(
                PublicEventSummary.builder().id(10L).build()
        ));

        PublicEventListQuery query = PublicEventListQuery.builder()
                .pageSize(1)
                .keyword("   ")
                .build();

        query.setCursor(PublicEventCursorCodec.encode(query, 50L));
        var result = service.queries().pagePublicEventResources(query);

        assertEquals(1, result.items().size());
        assertEquals(10L, result.items().get(0).getId());
        verify(examConverter).toSummaries(List.of(first));
        verify(timelineService).listTimelinesByTargets(TargetType.EXAM, List.of(10L));
        query.setCursor(result.nextCursor());
        assertEquals(10L, PublicEventCursorCodec.decode(query));
        verify(examInfoMapper).selectPageExams(null, null, null, 50L, 2);
    }

    @Test
    void getExamDetail_shouldRejectUnpublishedBeforeLoadingChildren() {
        PublicEventTestServices service = new PublicEventTestServices(org.mockito.Mockito.mock(CurrentAuthorization.class),
                org.mockito.Mockito.mock(EventContentService.class),
                examInfoMapper, examConverter, mediaService, mediaService, timelineService,
                redisService, interactService, examSubscriptionService, org.mockito.Mockito.mock(NotifyService.class), new EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()));
        service.managementAudit(org.mockito.Mockito.mock(AdminAuditJournal.class));
        when(examInfoMapper.selectByIdNotDeleted(88L)).thenReturn(PublicEvent.builder().id(88L).publishStatus(2).build());
        org.junit.jupiter.api.Assertions.assertThrows(ContractProblemException.class,
                () -> service.queries().getExamDetail(88L));
        org.mockito.Mockito.verifyNoInteractions(redisService, mediaService);
    }

    @Test
    void getExamDetail_shouldLoadAndReturnDetailWhenCacheMiss() {
        UserContext.setUserId(99L);
        PublicEventTestServices service = new PublicEventTestServices(org.mockito.Mockito.mock(CurrentAuthorization.class),
                org.mockito.Mockito.mock(EventContentService.class),
                examInfoMapper, examConverter, mediaService, mediaService, timelineService, redisService, interactService, examSubscriptionService, org.mockito.Mockito.mock(NotifyService.class), new EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()));
        service.managementAudit(org.mockito.Mockito.mock(AdminAuditJournal.class));

        PublicEvent examInfo = PublicEvent.builder().id(88L).userId(20L).publishStatus(1).build();
        PublicEventDetail eventDetail = PublicEventDetail.builder().id(88L).build();
        when(examInfoMapper.selectByIdNotDeleted(88L)).thenReturn(examInfo);
        when(examConverter.toDetail(examInfo)).thenReturn(eventDetail);
        when(mediaService.listAttachments(TargetType.EXAM, 88L)).thenReturn(List.of());
        when(timelineService.listTimelinesByTarget(TargetType.EXAM, 88L)).thenReturn(List.of());
        when(interactService.isLiked(TargetType.EXAM, 88L)).thenReturn(false);
        when(examInfoMapper.countLikes(88L)).thenReturn(3);
        when(examSubscriptionService.isSubscribed(88L)).thenReturn(false);

        PublicEventDetail result = service.queries().getExamDetail(88L);

        assertEquals(eventDetail, result);
        assertEquals(3, result.getLikeCount());
        verify(mediaService).listAttachments(TargetType.EXAM, 88L);
        verify(timelineService).listTimelinesByTarget(TargetType.EXAM, 88L);
    }

}
