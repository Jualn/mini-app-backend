package cn.jualn.miniapp.module.post;

import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.media.api.growth.GrowthMedia;
import cn.jualn.miniapp.module.post.api.GrowthQualification;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordService;
import cn.jualn.miniapp.module.post.web.growth.GrowthRecordController;
import cn.jualn.miniapp.module.user.model.UserBrief;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GrowthRecordMvcTest {
    GrowthRecordService records=mock(GrowthRecordService.class);
    MockMvc mvc(){return MockMvcBuilders.standaloneSetup(new GrowthRecordController(records)).setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler()).setMessageConverters(new MappingJackson2HttpMessageConverter(new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder()))).build();}
    @Test void sourceFailuresGiveSafeGuidanceAndOneDiagnosticPerRequest() throws Exception {
        var db = new org.springframework.jdbc.UncategorizedSQLException("read", "private SQL",
                new java.sql.SQLException("private SQL", "HY000", 1234));
        when(records.page(true, null, null, null, null, 20))
                .thenThrow(GrowthProblems.source(GrowthProblems.SourceFailure.BINDING_UNTRUSTED))
                .thenThrow(GrowthProblems.source(GrowthProblems.SourceFailure.RECORD_TRANSACTION, db));
        var logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try (var trace = MDC.putCloseable("traceId", "growth-test")) {
            var client = mvc();
            for (String action : List.of("Contact your administrator", "Try again later")) {
                String body = client.perform(get("/v1/users/me/growth-records"))
                        .andExpect(status().isServiceUnavailable())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.type").value("/problems/growth-source-unavailable"))
                        .andExpect(jsonPath("$.traceId").value("growth-test"))
                        .andExpect(jsonPath("$.detail").value(containsString(action)))
                        .andExpect(jsonPath("$.diagnostic").doesNotExist())
                        .andReturn().getResponse().getContentAsString();
                assertFalse(body.contains("HY000") || body.contains("private SQL") || body.contains("BINDING_UNTRUSTED")
                        || body.contains("RECORD_TRANSACTION"));
            }
            assertEquals(2, events.list.size());
            assertTrue(events.list.get(0).getFormattedMessage().contains("errorCategory=internal errorCode=GROWTH_BINDING_UNTRUSTED"));
            assertNull(events.list.get(0).getThrowableProxy());
            var failure = events.list.get(1);
            assertTrue(failure.getFormattedMessage().contains("errorCategory=database errorCode=GROWTH_RECORD_TRANSACTION exceptionType=UncategorizedSQLException sqlState=HY000 vendorCode=1234 origin=cn.jualn.miniapp.module.post.GrowthRecordMvcTest"));
            assertFalse(failure.getFormattedMessage().contains("private SQL"));
            assertNotNull(failure.getThrowableProxy());
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test void createsUnwrappedRepresentationWithStringIdsNumericCountsAndNoStore() throws Exception {
        var at=OffsetDateTime.parse("2026-11-03T12:00:00+08:00");var value=new GrowthRecord.Record(new GrowthRecord.Link(123,"person","branch","GROWTH"),UserBrief.builder().id(1L).nickname("author").build(),null,"content",List.of(),at,null,List.of(),new GrowthRecord.Lifecycle(at,"123:0",null,"PRIVATE","CHECKING",false,false,null),List.of("EDIT","DELETE"),0,0,0,0);
        when(records.create(any(),any())).thenReturn(value);
        mvc().perform(post("/v1/growth-records").header("Idempotency-Key","growth-key-123456").contentType("application/json").content("{\"organizationId\":\"branch\",\"recordType\":\"GROWTH\",\"content\":\"content\",\"mediaIds\":[]}"))
            .andExpect(status().isCreated()).andExpect(header().string("Location","/v1/growth-records/123")).andExpect(header().string("Cache-Control","no-store")).andExpect(header().string("Vary","Authorization"))
            .andExpect(jsonPath("$.link.postId").value("123")).andExpect(jsonPath("$.likeCount").isNumber()).andExpect(jsonPath("$.lifecycle.effectiveVersion").value(org.hamcrest.Matchers.nullValue())).andExpect(jsonPath("$.code").doesNotExist());
    }
    @Test void noBindingContextOmitsOptionalPersonAndMediaRegistrationIsCreated() throws Exception {
        when(records.context()).thenReturn(new GrowthQualification.Context(null,OffsetDateTime.now(),List.of()));
        mvc().perform(get("/v1/users/me/growth-publishing-context")).andExpect(status().isOk()).andExpect(jsonPath("$.personId").doesNotExist()).andExpect(jsonPath("$.organizations").isEmpty());
        when(records.register(anyString(),anyInt())).thenReturn(new GrowthMedia.File(22,"IMAGE","image.png","image/png",100,"CHECKING","https://api.example.test/v1/media/files/22/content",OffsetDateTime.now().plusHours(24)));
        mvc().perform(post("/v1/growth-media").contentType("application/json").content("{\"uploadId\":\"upload\",\"fileIndex\":0}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.mediaId").value("22")).andExpect(jsonPath("$.sizeBytes").isNumber());
        var credentials=new GrowthMedia.Credentials("private","region",List.of("growth-record/upload/key"),"id","secret","token",1900000000L,null);
        when(records.upload(any())).thenReturn(new GrowthMedia.Upload("upload",OffsetDateTime.now().plusMinutes(10),OffsetDateTime.now().plusHours(24),credentials));
        mvc().perform(post("/v1/growth-media/uploads").contentType("application/json").content("{\"organizationId\":\"branch\",\"recordType\":\"GROWTH\",\"files\":[{\"kind\":\"IMAGE\",\"originalName\":\"image.png\",\"contentType\":\"image/png\",\"sizeBytes\":100}]}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.credentials.expiredTime").isNumber());
    }
    @Test void unknownCreateFieldsAreRejectedBeforeServiceInvocation() throws Exception {
        mvc().perform(post("/v1/growth-records").header("Idempotency-Key","growth-key-123456").contentType("application/json").content("{\"organizationId\":\"branch\",\"recordType\":\"GROWTH\",\"personId\":\"forged\",\"content\":\"content\",\"mediaIds\":[]}"))
            .andExpect(status().isBadRequest());verifyNoInteractions(records);
    }
}
