package cn.jualn.miniapp.common.exception;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cn.jualn.miniapp.config.JacksonConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasKey;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {
    private final Logger handlerLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private ListAppender<ILoggingEvent> logAppender;

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new FailureController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(
                    new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder())))
            .build();

    @AfterEach
    void clearTrace() {
        handlerLogger.detachAppender(logAppender);
        MDC.clear();
    }

    @BeforeEach
    void captureHandlerLogs() {
        logAppender = new ListAppender<>();
        logAppender.start();
        handlerLogger.addAppender(logAppender);
    }

    @Test
    void validationFailureUsesStructuredProblemDetails() throws Exception {
        mvc.perform(post("/test/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors[0].in").value("body"))
                .andExpect(jsonPath("$.errors[0].pointer").value("/title"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$", not(hasKey("code"))));

        assertEquals(0, errorLogCount());
    }

    @Test
    void businessFailureUsesStableTypeAndRealHttpStatus() throws Exception {
        MDC.put("traceId", "trace-123");
        mvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/conflict"))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("本场活动名额已满"))
                .andExpect(jsonPath("$.traceId").value("trace-123"));

        assertEquals(0, errorLogCount());
    }

    @Test
    void articleSafetyProblemSeparatesMachineReasonFromEnglishDetail() throws Exception {
        MDC.put("traceId", "trace-article-safety");
        mvc.perform(get("/test/article-safety"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/content-safety-check-unavailable"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.safetyCheckReason").value("image-acceptance-pending"))
                .andExpect(jsonPath("$.detail").value("The image safety check timed out. Images without a recorded WeChat acknowledgement: 2."))
                .andExpect(jsonPath("$.traceId").value("trace-article-safety"))
                .andExpect(jsonPath("$", not(hasKey("code"))));
    }

    @Test
    void unexpectedFailureIsSanitized() throws Exception {
        mvc.perform(get("/test/failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.type").value("/problems/internal-error"))
                .andExpect(jsonPath("$.detail").value("服务器内部错误"))
                .andExpect(jsonPath("$", not(hasKey("data"))));

        assertEquals(1, errorLogCount());
    }

    @Test
    void externalFailurePreservesStatusAndDoesNotExposeProviderDetail() throws Exception {
        mvc.perform(get("/test/external-unavailable"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("/problems/external-service-error"))
                .andExpect(jsonPath("$.title").value("Service Unavailable"))
                .andExpect(jsonPath("$.detail").value("服务号通知模板不可用"))
                .andExpect(jsonPath("$", not(hasKey("provider"))))
                .andExpect(jsonPath("$", not(hasKey("code"))));

        assertEquals(1, errorLogCount());
    }

    @Test
    void requiredAndStaleRevisionsHaveDifferentPublicProblems() {
        var handler = new GlobalExceptionHandler();
        var missing = handler.handleContractProblem(ContractProblemException.preconditionRequired());
        var stale = handler.handleContractProblem(ContractProblemException.preconditionFailed());
        assertEquals(428, missing.getStatusCode().value());
        assertEquals("/problems/revision-required", missing.getBody().getType().toString());
        assertEquals(412, stale.getStatusCode().value());
        assertEquals("/problems/revision-mismatch", stale.getBody().getType().toString());
    }

    @Test
    void providerCodeCannotInjectLogLinesOrUnboundedText() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        for (String code : new String[]{"40029\nsecret=injected", "x".repeat(65), "${jndi:ldap://example.invalid}"}) {
            var response = handler.handleContractProblem(
                    ContractProblemException.externalServiceUnavailable("Upstream unavailable", code));
            assertEquals(502, response.getStatusCode().value());
            assertFalse(response.getBody().toString().contains(code));
        }
        assertEquals(3, errorLogCount());
        for (ILoggingEvent event : logAppender.list) {
            org.junit.jupiter.api.Assertions.assertTrue(event.getFormattedMessage().contains("providerCode=unknown"));
            assertFalse(event.getFormattedMessage().contains("secret"));
            org.junit.jupiter.api.Assertions.assertNull(event.getThrowableProxy());
        }
    }

    private long errorLogCount() {
        return logAppender.list.stream()
                .filter(event -> event.getLevel() == Level.ERROR)
                .count();
    }

    @RestController
    static class FailureController {
        @PostMapping("/test/validation")
        void validate(@Valid @RequestBody ValidationRequest request) {
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw ContractProblemException.conflict("conflict", "本场活动名额已满");
        }

        @GetMapping("/test/failure")
        void failure() {
            throw new IllegalStateException("internal database topology");
        }

        @GetMapping("/test/article-safety")
        void articleSafety() {
            throw ContractProblemException.articleSafetyUnavailable("image-acceptance-pending",
                    "The image safety check timed out. Images without a recorded WeChat acknowledgement: 2.");
        }

        @GetMapping("/test/external-unavailable")
        void externalUnavailable() {
            throw ContractProblemException.dependencyUnavailable("/problems/external-service-error", "wechat", "服务号通知模板不可用");
        }
    }

    record ValidationRequest(@NotBlank String title) {
    }
}
