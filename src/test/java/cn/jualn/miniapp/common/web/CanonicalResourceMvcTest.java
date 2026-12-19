package cn.jualn.miniapp.common.web;

import cn.jualn.miniapp.module.activity.model.ActivityCategory;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.module.activity.model.query.ActivityDetail;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.model.registration.RegistrationVersionCondition;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationWriteResult;
import cn.jualn.miniapp.module.activity.model.notification.ActivitySubscription;
import cn.jualn.miniapp.module.activity.model.query.ActivityDiscoveryPage;
import cn.jualn.miniapp.module.activity.web.query.CanonicalActivityController;
import cn.jualn.miniapp.module.activity.web.registration.CanonicalActivityRegistrationController;
import cn.jualn.miniapp.module.activity.web.query.ActivityResourceConverter;
import cn.jualn.miniapp.module.activity.web.registration.PersonalRegistrationConverter;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationRecords;
import cn.jualn.miniapp.module.activity.service.query.ActivityQueries;
import cn.jualn.miniapp.module.eventcontent.model.EventContact;
import cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.service.subscription.SubscriptionState;
import cn.jualn.miniapp.module.publicevent.web.query.CanonicalPublicEventController;
import cn.jualn.miniapp.module.publicevent.web.query.PublicEventResourceConverter;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventQueries;
import cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventSubscriptionService;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.web.attachment.CanonicalAttachmentController;
import cn.jualn.miniapp.module.media.api.attachment.AttachmentConverter;
import cn.jualn.miniapp.module.media.service.attachment.AttachmentReadService;
import cn.jualn.miniapp.module.media.TestMediaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real MVC binding/serialization; Service doubles do not claim database or authentication proof. */
class CanonicalResourceMvcTest {
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule())
            .addMixIn(org.springframework.http.ProblemDetail.class, org.springframework.http.converter.json.ProblemDetailJacksonMixin.class)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final ActivityQueries activities = mock(ActivityQueries.class);
    private final ActivityEnrollmentService subscriptions = mock(ActivityEnrollmentService.class);
    private final ActivityRegistrationService registrations = mock(ActivityRegistrationService.class);
    private final PublicEventQueries events = mock(PublicEventQueries.class);
    private final PublicEventSubscriptionService eventSubscriptions = mock(PublicEventSubscriptionService.class);
    private final AttachmentReadService attachments = mock(AttachmentReadService.class);
    private final TestMediaService media = mock(TestMediaService.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.standaloneSetup(
                new CanonicalActivityController(activities, subscriptions, new ActivityResourceConverter(mapper)),
                new CanonicalActivityRegistrationController(registrations, mock(ActivityRegistrationRecords.class), new PersonalRegistrationConverter()),
                new CanonicalPublicEventController(events, eventSubscriptions, new PublicEventResourceConverter()),
                new CanonicalAttachmentController(attachments, media, org.mockito.Mockito.mock(cn.jualn.miniapp.module.media.service.attachment.AttachmentRegistrationService.class), new AttachmentConverter(), org.mockito.Mockito.mock(cn.jualn.miniapp.module.media.service.attachment.AttachmentManagementService.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
    }

    @Test
    void attachmentContainsOnlySafeMetadataAndMapsNotFound() throws Exception {
        when(attachments.getPublicAttachment(7L)).thenReturn(AttachmentMetadata.builder().id(7L)
                .type(MediaType.PDF).originalName("guide.pdf").url("https://example.test/guide.pdf")
                .objectKey("private-storage-key").targetId(9L).targetType(2).build());
        mvc.perform(get("/v1/attachments/7")).andExpect(status().isOk())
                .andExpect(jsonPath("$.attachmentId").value("7"))
                .andExpect(jsonPath("$.kind").value("PDF"))
                .andExpect(jsonPath("$.objectKey").doesNotExist())
                .andExpect(jsonPath("$.targetId").doesNotExist());
        when(attachments.getPublicAttachment(8L)).thenThrow(ContractProblemException.notFound("附件不存在"));
        mvc.perform(get("/v1/attachments/8")).andExpect(status().isNotFound());
    }

    @Test
    void activityPreservesContactKeysAndDoesNotInventPlatformCount() throws Exception {
        var deadline = cn.jualn.miniapp.module.timeline.model.TimelineFact.builder()
                .nodeKey("deadline").nodeType("REGISTRATION_END").label("截止")
                .startTime(LocalDateTime.of(2026, 10, 1, 18, 0)).startPrecision(2)
                .sortOrder(0).build();
        var value = ActivityDetail.builder().id(9L).title("Activity").summary("Summary")
                .category(ActivityCategory.OTHER).organizer("Campus").audienceDepartmentIds("[]").audienceSummary("Campus")
                .registrationMode(3).participantMode(1).publishStatus(1).lifecycleStatus(0)
                .cardTimeline(deadline)
                .evaluatedAt(LocalDateTime.of(2026, 9, 13, 12, 0)).participationState("EXTERNAL")
                .contacts(List.of(new EventContact("office-b", "B", "b@example.test", null),
                        new EventContact("office-a", "A", "a@example.test", "Evenings")))
                .sections(List.of()).actions(List.of()).timelineItems(List.of(deadline))
                .attachmentItems(List.of()).build();
        when(activities.getActivityResource(9L)).thenReturn(value);
        mvc.perform(get("/v1/activities/9")).andExpect(status().isOk())
                .andExpect(jsonPath("$.contacts[0].contactKey").value("office-b"))
                .andExpect(jsonPath("$.contacts[1].remark").value("Evenings"))
                .andExpect(jsonPath("$.availability.evaluatedAt").value("2026-09-13T12:00:00+08:00"))
                .andExpect(jsonPath("$.platformRegistrationCount").doesNotExist())
                .andExpect(jsonPath("$.registrationForm").doesNotExist())
                .andExpect(jsonPath("$.registrationStartTime").doesNotExist())
                .andExpect(jsonPath("$.primaryStartTime").doesNotExist())
                .andExpect(jsonPath("$.cardTimeline.nodeKey").value("deadline"))
                .andExpect(jsonPath("$.cardTimeline.schedule.kind").value("EXACT_POINT"))
                .andExpect(jsonPath("$.cardTimeline.schedule.time").value("2026-10-01T18:00:00+08:00"))
                .andExpect(jsonPath("$.cardTimeline.schedule.startTime").doesNotExist())
                .andExpect(jsonPath("$.timeline[0].nodeKey").value("deadline"));
    }

    @Test
    void publicEventPreservesMultipleContactsAndTerminalLifecycle() throws Exception {
        var value = PublicEventDetail.builder().id(4L).title("Results").summary("Summary")
                .eventType(1).sourceName("Office").publishStatus(1).lifecycleStatus(1)
                .contacts(List.of(new EventContact("one", "One", "123", null),
                        new EventContact("two", "Two", "456", null)))
                .sections(List.of()).actions(List.of()).timelineItems(List.of()).attachmentItems(List.of()).build();
        when(events.getPublicEventResource(4L)).thenReturn(value);
        mvc.perform(get("/v1/public-events/4")).andExpect(status().isOk())
                .andExpect(jsonPath("$.contacts.length()").value(2))
                .andExpect(jsonPath("$.contacts[1].contactKey").value("two"))
                .andExpect(jsonPath("$.lifecycleStatus").value("ENDED"));
    }

    @Test
    void discoveryBindsExplicitQueriesAndKeepsOmittedAudienceFallback() throws Exception {
        when(activities.pageActivityResources(any())).thenReturn(new ActivityDiscoveryPage(List.of(), null));
        mvc.perform(get("/v1/activities").param("audienceFilter", "DEPARTMENT")
                .param("departmentId", "information").param("category", "COMPETITION")
                .param("lifecycleStatus", "ACTIVE").param("q", "robot"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isArray());
        var captor = org.mockito.ArgumentCaptor.forClass(cn.jualn.miniapp.module.activity.model.query.ActivityListQuery.class);
        org.mockito.Mockito.verify(activities).pageActivityResources(captor.capture());
        var query = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("DEPARTMENT", query.getAudienceFilter());
        org.junit.jupiter.api.Assertions.assertEquals("information", query.getDepartmentId());
        org.junit.jupiter.api.Assertions.assertEquals("robot", query.getKeyword());
        org.junit.jupiter.api.Assertions.assertEquals(0, query.getLifecycleStatus());
        org.junit.jupiter.api.Assertions.assertFalse(query.isCampusAudienceOnly());
        mvc.perform(get("/v1/activities")).andExpect(status().isOk());
        org.mockito.Mockito.verify(activities, org.mockito.Mockito.times(2)).pageActivityResources(captor.capture());
        org.junit.jupiter.api.Assertions.assertTrue(captor.getValue().isCampusAudienceOnly());
        org.junit.jupiter.api.Assertions.assertNull(captor.getValue().getAudienceFilter());
    }

    @Test
    void discoveryRejectsInvalidCombinationsWithQueryViolations() throws Exception {
        String[][] invalid = {
                {"DEPARTMENT", null, "departmentId"}, {"DEPARTMENT", "1", "departmentId"},
                {"DEPARTMENT", "unknown", "departmentId"}, {"DEPARTMENT", "", "departmentId"},
                {"CAMPUS", "information", "departmentId"}, {"ALL", "information", "departmentId"},
                {null, "information", "departmentId"}, {"unknown", null, "audienceFilter"},
                {"", null, "audienceFilter"}
        };
        for (String[] values : invalid) {
            var request = get("/v1/activities");
            if (values[0] != null) request.param("audienceFilter", values[0]);
            if (values[1] != null) request.param("departmentId", values[1]);
            mvc.perform(request).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                    .andExpect(jsonPath("$.errors[0].in").value("query"))
                    .andExpect(jsonPath("$.errors[0].pointer").value("/" + values[2]));
        }
        for (String field : List.of("category", "lifecycleStatus", "sort", "q")) {
            mvc.perform(get("/v1/activities").param(field, field.equals("q") ? " " : "unknown"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].pointer").value("/" + field));
        }
        org.mockito.Mockito.verifyNoInteractions(activities);
    }

    @Test
    void activityDetailPreservesEveryPersistedActionType() throws Exception {
        var types = List.of("OFFICIAL_SITE", "JOIN_GROUP", "EMAIL_SUBMISSION", "OFFICIAL_NOTICE",
                "VIEW_ATTACHMENT", "DOWNLOAD", "EXTERNAL_REGISTRATION", "OTHER");
        var actions = java.util.stream.IntStream.range(0, types.size()).mapToObj(index ->
                EventParticipationAction.builder().actionKey("action-" + index).actionType(index + 1)
                        .label(types.get(index)).description("Synthetic action")
                        .targetValue("EMAIL_SUBMISSION".equals(types.get(index))
                                ? "mailto:office@example.test" : "https://example.test/action/" + index)
                        .sortOrder(index).build()).toList();
        var value = ActivityDetail.builder().id(9L).title("Activity").summary("Summary")
                .category(ActivityCategory.OTHER).organizer("Campus").audienceDepartmentIds("[]").audienceSummary("Campus")
                .registrationMode(3).participantMode(1).publishStatus(1).lifecycleStatus(0)
                .evaluatedAt(LocalDateTime.of(2026, 10, 8, 13, 0)).participationState("EXTERNAL")
                .contacts(List.of()).sections(List.of()).actions(actions)
                .timelineItems(List.of()).attachmentItems(List.of()).build();
        when(activities.getActivityResource(9L)).thenReturn(value);
        var response = mvc.perform(get("/v1/activities/9")).andExpect(status().isOk())
                .andExpect(jsonPath("$.actions.length()").value(types.size()));
        for (int index = 0; index < types.size(); index++) {
            response.andExpect(jsonPath("$.actions[" + index + "].type").value(types.get(index)))
                    .andExpect(jsonPath("$.actions[" + index + "].actionKey").value("action-" + index))
                    .andExpect(jsonPath("$.actions[" + index + "].url").value(actions.get(index).getTargetValue()));
        }
    }

    @Test
    void subscriptionUsesPutAndOmitsTimestampForInactiveRelationship() throws Exception {
        when(subscriptions.subscribeWithState(9L)).thenReturn(new ActivitySubscription(true,
                LocalDateTime.of(2026, 9, 13, 12, 0)));
        when(eventSubscriptions.getSubscriptionState(4L)).thenReturn(new SubscriptionState(false, null));
        mvc.perform(put("/v1/activities/9/subscription")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.subscribedAt").value("2026-09-13T12:00:00+08:00"));
        mvc.perform(get("/v1/public-events/4/subscription")).andExpect(status().isOk())
                .andExpect(jsonPath("$.subscribed").value(false))
                .andExpect(jsonPath("$.subscribedAt").doesNotExist());
    }

    @Test
    void submissionAndRestorationHaveDistinctStatusAndConditionalHeaders() throws Exception {
        ActivityRegistrationDetails receipt = receipt();
        String request = "{\"formVersion\":\"form-v1\",\"answers\":[{\"fieldKey\":\"name\",\"value\":\"Alice\"}]}";
        var answers = new ObjectMapper().readTree(request).get("answers");
        var expectedVersion = new RegistrationVersionCondition(3L, 2L);
        when(registrations.submitContract(eq(9L), eq("form-v1"), eq(answers), isNull(), isNull()))
                .thenReturn(new ActivityRegistrationWriteResult(receipt, true));
        when(registrations.submitContract(eq(9L), eq("form-v1"), eq(answers), eq(expectedVersion), isNull()))
                .thenReturn(new ActivityRegistrationWriteResult(receipt, false));
        mvc.perform(post("/v1/activities/9/registrations").contentType("application/json").content(request))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/v1/activities/9/registrations/me"))
                .andExpect(header().exists("ETag")).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.registrationId").value("3"))
                .andExpect(jsonPath("$.canModify").value(false)).andExpect(jsonPath("$.userId").doesNotExist());
        mvc.perform(post("/v1/activities/9/registrations").header("If-Match", "\"activity-registration-3-v2\"")
                        .contentType("application/json").content(request))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.registrationId").value("3"));
        org.mockito.Mockito.verify(registrations)
                .submitContract(eq(9L), eq("form-v1"), eq(answers), isNull(), isNull());
        org.mockito.Mockito.verify(registrations)
                .submitContract(eq(9L), eq("form-v1"), eq(answers), eq(expectedVersion), isNull());
        when(registrations.cancelMineContract(9L, new RegistrationVersionCondition(3L, 1L)))
                .thenThrow(ContractProblemException.preconditionFailed());
        mvc.perform(post("/v1/activities/9/registrations/me:cancel").header("If-Match", "\"activity-registration-3-v1\""))
                .andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.status").value(412))
                .andExpect(jsonPath("$.type").value("/problems/revision-mismatch"));
    }

    @Test
    void malformedRequestAndUnsupportedSortAreRejectedByHttpBoundary() throws Exception {
        mvc.perform(post("/v1/activities/9/registrations").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/v1/activities").param("sort", "id"))
                .andExpect(status().isBadRequest());
        when(activities.pageActivityResources(any())).thenReturn(new ActivityDiscoveryPage(List.of(), null));
        mvc.perform(get("/v1/activities")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray()).andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(post("/v1/activities/9/registrations/me:cancel")
                        .header("If-Match", "W/\"activity-registration-3-v1\""))
                .andExpect(status().isPreconditionFailed());
    }

    private ActivityRegistrationDetails receipt() throws Exception {
        var value = new ActivityRegistrationDetails();
        value.setId(3L);
        value.setActivityId(9L);
        value.setUserId(99L);
        value.setStatus(1);
        value.setContractVersion(3L);
        value.setFormVersion("form-v1");
        value.setFormData(mapper.readTree("{\"name\":\"Alice\"}"));
        value.setSubmittedAt(LocalDateTime.of(2026, 9, 13, 12, 0));
        value.setUpdatedAt(value.getSubmittedAt());
        value.setCanModify(false);
        value.setCanCancel(true);
        return value;
    }
}
