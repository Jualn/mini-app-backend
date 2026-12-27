package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.learningtask.api.LearningReviewCorrections;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningAssignmentMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningPreviewMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningSubmissionMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskMapper;
import cn.jualn.miniapp.module.learningtask.model.CreditPeriod;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.credit.CreditBackfillCommand;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningTaskCreditChanges;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskDrafts;
import cn.jualn.miniapp.module.learningtask.service.draft.SaveDraftCommand;
import cn.jualn.miniapp.module.learningtask.service.publication.ApplyPreviewCommand;
import cn.jualn.miniapp.module.learningtask.service.publication.PreviewAudienceCommand;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskReviews;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskSubmitterSummaryReader;
import cn.jualn.miniapp.module.learningtask.service.submission.SubmitMaterialCommand;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.boot.web.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.DispatcherServlet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Real Jackson, Spring proxies and transaction completion. JDBC, providers and rows are doubles. */
class LearningTaskTransactionReplayTest {
    // Frozen output of cd044f7 LearningTaskBO + LearningTaskStorageJson + application JacksonConfig.
    private static final String RECEIPT = """
            {"task":{"taskId":"42","title":"旧任务","description":"正文","articleId":null,"status":"DRAFT","requirements":{"confirmationRequired":true,"minimumTextLength":0,"minimumFiles":0,"maximumFiles":0,"allowedFileKinds":[]},"reviewRequired":false,"firstDeadline":"2026-10-17T08:00:00.123456","deadlineRevision":"1","audience":{"personIds":[],"accountUserIds":["9"],"filters":[],"authorizedScopeId":null},"revision":"1","createdBy":"7","createdAt":"2026-10-17T08:00:00.123456","updatedAt":"2026-10-17T08:00:00.123456","publishedAt":null,"closedAt":null,"cancelledAt":null,"cancelledBy":null,"cancellationReason":null,"articleAvailability":null,"managementTarget":null,"configurationVersion":"1","allowSupplement":true,"credit":null,"replacesTaskId":null,"carriedAssignmentIds":null},"assignment":null,"submission":null,"preview":null,"addedCount":0,"alreadyAssignedCount":0}
            """.strip();
    private static final LocalDateTime DEADLINE = LocalDateTime.parse("2026-10-17T08:00:00.123456");
    private static final TaskAudience AUDIENCE = new TaskAudience(List.of(), List.of("9"), List.of(), null);
    private static final SaveDraftCommand DRAFT = new SaveDraftCommand("旧任务", "正文", null,
            new TaskRequirements(true, 0, 0, 0, List.of()), false, DEADLINE, AUDIENCE);
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final LearningTaskLedgerMapper ledger = mock(LearningTaskLedgerMapper.class);
    private final LearningTaskMapper tasks = mock(LearningTaskMapper.class);
    private final TestTaskPorts providers = mock(TestTaskPorts.class);
    private final Connection jdbc = mock(Connection.class);

    @TestConfiguration
    @EnableTransactionManagement
    @Import(LearningTaskUseCases.class)
    static class Transactions {}

    @BeforeEach
    void wire() throws Exception {
        var data = mock(DataSource.class);
        when(data.getConnection()).thenReturn(jdbc);
        when(jdbc.getAutoCommit()).thenReturn(true);
        when(jdbc.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        context.registerBean(DataSourceTransactionManager.class, () -> new DataSourceTransactionManager(data));
        context.registerBean("applicationClock", Clock.class,
                () -> Clock.fixed(Instant.parse("2026-10-01T00:00:00Z"), ZoneOffset.UTC));
        context.registerBean(ObjectMapper.class, () -> new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder()));
        context.registerBean(LearningTaskMapper.class, () -> tasks);
        context.registerBean(LearningTaskLedgerMapper.class, () -> ledger);
        context.registerBean(TestTaskPorts.class, () -> providers);
        context.registerBean(LearningAssignmentMapper.class, () -> mock(LearningAssignmentMapper.class));
        context.registerBean(LearningPreviewMapper.class, () -> mock(LearningPreviewMapper.class));
        context.registerBean(LearningSubmissionMapper.class, () -> mock(LearningSubmissionMapper.class));
        context.registerBean(AdminAuditJournal.class, () -> mock(AdminAuditJournal.class));
        context.registerBean(LearningTaskSubmitterSummaryReader.class, () -> mock(LearningTaskSubmitterSummaryReader.class));
        context.register(Transactions.class);
        context.refresh();
        when(providers.authorize(TaskAction.CREATE, null, null)).thenReturn(7L);
    }

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void originalCommandFingerprintsAndBothPersistedTimeFormatsSurvive() {
        var receipts = context.getBean(LearningTaskReceipts.class);
        assertEquals("accf3e3186550b72af0d1a4290120f90ade43d0dad180f4417f0f585b589dbea", receipts.request(7, false, "createLearningTask", 0, "key", DRAFT).getFingerprint());
        assertEquals("e5ac7108f87aebe4be203f24f66baed771cbb8d525d64fdbd1337c37d18f7e2a", receipts.request(7, false, "previewLearningTaskAudience",
                42, "key", new PreviewAudienceCommand(PublicationPurpose.PUBLISH, AUDIENCE)).getFingerprint());
        assertEquals("e0fd97f0094a2ba7d74d716c5f6cffbe1a3171e77dc2e984269d5beda6421005", receipts.request(7, false, "publishLearningTask",
                42, "key", new ApplyPreviewCommand(8, null)).getFingerprint());
        assertEquals("a9d93d46d53554c90d5b996ef2eb6f637e4e3bf508ef70ba9b8113492edd157e", receipts.request(9, true, "submitLearningTask",
                42, "key", new SubmitMaterialCommand("正文", List.of(88L), true)).getFingerprint());
        var storage = context.getBean(LearningTaskStorageJson.class);
        assertEquals(RECEIPT, storage.writeTaskReceipt(storage.readTaskReceipt(RECEIPT)));
        String previous = RECEIPT.replace("2026-10-17T08:00:00.123456", "2026-10-17 08:00:00");
        assertEquals(DEADLINE.withNano(0), storage.readTaskReceipt(previous).firstDeadline());
    }

    @Test
    void historicalAssignmentCreditProjectionRetainsOnlyStoredFields() throws Exception {
        var storage = context.getBean(LearningTaskStorageJson.class);
        var json = context.getBean(ObjectMapper.class);
        for (String historicalProjection : List.of(
                """
                {"state":"NOT_COUNTED","statusText":"尚未提交学习成果"}
                """,
                """
                {"state":"COUNTED","statusText":"学习成果已通过","entryId":"entry-1","points":"1.50"}
                """)) {
            var assignment = "{\"assignmentId\":\"19\",\"taskId\":\"42\",\"creditResult\":" + historicalProjection.strip() + "}";
            var receipt = RECEIPT.replace("\"assignment\":null", "\"assignment\":" + assignment);
            var decoded = storage.readSubmissionReceipt(receipt).assignment().creditResult();
            assertEquals(json.readTree(historicalProjection), json.readTree(storage.write(decoded)));
        }
    }

    @Test
    void creditBackfillReplaysExplicitDateAndTypedEntriesWithoutReposting() throws Exception {
        // Keep the durable receipt evidence and verify the new canonical date participates in the fingerprint.
        String details = """
                {"entries":[{"entryId":"entry-1","personId":"person-1","organizationId":"organization-1",
                "plan":{"planId":"plan-1","revisionId":"revision-1"},"project":"LEARNING_TASK",
                "creditedOn":"2026-12-15","scopePeriod":{"from":"2026-10-01","through":"2026-12-31"},
                "source":{"kind":"LEARNING_TASK","taskId":"42","assignmentId":"33","submissionId":"57"},
                "state":"COUNTED","reasonCode":"COUNTED","statusText":"学习成果已通过","points":"1.50",
                "postedAt":"2026-12-15T09:12:13.123456+08:00","version":"1"}],
                "skipped":[{"assignmentId":"34","reason":"ALREADY_COUNTED"}]}
                """.strip();
        var stored = new LearningTaskLedgerMapper.Request();
        stored.setContractRevision("PERSON_V66");
        stored.setFingerprint("463f10207f0904ee53dfd6f08ea2a2ca3274f9a90ab2a6ebf6c68e352df60f65");
        stored.setResult(RECEIPT.substring(0, RECEIPT.length() - 1) + ",\"details\":" + details + "}");
        when(ledger.lockRequest(any())).thenReturn(stored);
        var task = new LearningTask();
        task.setId(42L);
        when(tasks.lock(42L)).thenReturn(task);
        when(providers.authorize(TaskAction.CREDIT_MANAGE, 42L, null)).thenReturn(7L);

        var command = new CreditBackfillCommand(List.of(33L, 34L), new CreditSelection("plan-1", "revision-1",
                new CreditPeriod(LocalDate.parse("2026-10-01"), LocalDate.parse("2026-12-31")), null, LocalDate.parse("2026-12-15")), "历史补算");
        var result = context.getBean(LearningTaskCreditChanges.class).backfillCredit(42L, command, "legacy-backfill");
        var json = context.getBean(ObjectMapper.class);
        var original = json.readTree(details);
        assertEquals(original.path("entries"), json.valueToTree(result.entries()));
        assertEquals(original.path("skipped"), json.valueToTree(result.skipped()));
        assertEquals(42L, result.task().taskId());
        verify(providers).authorize(TaskAction.CREDIT_MANAGE, 42L, null);
        verify(providers, never()).creditEntry(any(), anyLong());
        verify(ledger, never()).finish(any());
    }

    @Test
    void historicalCreateReplaysOnlyAfterCurrentScopeCheckWithoutRepeatingSafetyOrWrites() {
        var stored = new LearningTaskLedgerMapper.Request();
        stored.setFingerprint("accf3e3186550b72af0d1a4290120f90ade43d0dad180f4417f0f585b589dbea");
        stored.setContractRevision("PERSON_V66");
        stored.setResult(RECEIPT);
        when(ledger.findRequest(any())).thenReturn(stored);
        var current = new LearningTask();
        current.setId(42L);
        current.setCreatedBy(17L);
        when(tasks.lock(42L)).thenReturn(current);
        var drafts = context.getBean(LearningTaskDrafts.class);
        var replay = drafts.create(DRAFT, "key");
        assertEquals(RECEIPT, context.getBean(LearningTaskStorageJson.class).writeTaskReceipt(replay));
        verify(providers).authorize(TaskAction.CREATE, 42L, 17L);
        when(providers.authorize(TaskAction.CREATE, 42L, 17L)).thenThrow(new IllegalStateException("revoked"));
        assertThrows(IllegalStateException.class, () -> drafts.create(DRAFT, "key"));
        verify(providers, never()).textSafety(anyLong(), anyString());
        verify(ledger, never()).claim(any());
        verify(tasks, never()).insert(any(LearningTask.class));
    }

    @Test
    void safetyRunsOutsideWritesAndARevocationAtBeforeCommitRollsBackTheFinalWrite() throws Exception {
        assertTrue(AopUtils.isAopProxy(context.getBean(LearningReviewCorrections.class)));
        assertTrue(AopUtils.isAopProxy(context.getBean(LearningTaskReviews.class)));
        doAnswer(invocation -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return null;
        }).when(providers).textSafety(7L, "旧任务\n正文");
        when(ledger.lockRequest(any())).thenAnswer(invocation -> {
            assertEquals(Connection.TRANSACTION_REPEATABLE_READ,
                    TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
            var request = invocation.getArgument(0, LearningTaskLedgerMapper.Request.class);
            request.setContractRevision("PERSON_V66");
            return request;
        });
        when(tasks.insert(any(LearningTask.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, LearningTask.class).setId(42L);
            return 1;
        });
        when(ledger.finish(any())).thenReturn(1);
        doNothing().doThrow(new IllegalStateException("revoked at commit")).when(providers).finish(7, false);
        var drafts = context.getBean(LearningTaskDrafts.class);
        assertEquals("revoked at commit", assertThrows(IllegalStateException.class, () -> drafts.create(DRAFT, "key")).getMessage());
        var order = inOrder(jdbc, providers, ledger);
        order.verify(jdbc).commit(); // candidate check
        order.verify(providers).textSafety(7L, "旧任务\n正文");
        order.verify(providers).finish(7L, false);
        order.verify(ledger).finish(any());
        order.verify(providers).finish(7L, false);
        order.verify(jdbc).rollback();
    }

    @TestConfiguration
    @org.springframework.web.servlet.config.annotation.EnableWebMvc
    @Import({LearningTaskDraftController.class, LearningTaskDraftConverter.class})
    static class Web implements org.springframework.web.servlet.config.annotation.WebMvcConfigurer {
        private final ObjectMapper json;

        Web(ObjectMapper json) { this.json = json; }

        @Bean TomcatServletWebServerFactory server() throws Exception {
            var factory = new TomcatServletWebServerFactory(0);
            factory.setAddress(java.net.InetAddress.getByName("127.0.0.1"));
            return factory;
        }

        @Bean ServletRegistrationBean<DispatcherServlet> dispatcher(org.springframework.web.context.WebApplicationContext context) {
            return new ServletRegistrationBean<>(new DispatcherServlet(context), "/");
        }

        @Override
        public void extendMessageConverters(List<org.springframework.http.converter.HttpMessageConverter<?>> converters) {
            for (var converter : converters) {
                if (converter instanceof MappingJackson2HttpMessageConverter jackson) jackson.setObjectMapper(json);
            }
        }
    }

    @Test
    void realHttpCreateAndReplayKeepLocationStrongTagAndWireBody() throws Exception {
        var stored = new java.util.concurrent.atomic.AtomicReference<LearningTaskLedgerMapper.Request>();
        var row = new java.util.concurrent.atomic.AtomicReference<LearningTask>();
        when(ledger.findRequest(any())).thenAnswer(invocation -> stored.get());
        when(ledger.lockRequest(any())).thenAnswer(invocation -> {
            var request = invocation.getArgument(0, LearningTaskLedgerMapper.Request.class);
            request.setContractRevision("PERSON_V66");
            return request;
        });
        when(ledger.finish(any())).thenAnswer(invocation -> { stored.set(invocation.getArgument(0)); return 1; });
        when(tasks.insert(any(LearningTask.class))).thenAnswer(invocation -> {
            row.set(invocation.getArgument(0));
            row.get().setId(42L);
            return 1;
        });
        when(tasks.lock(42L)).thenAnswer(invocation -> row.get());
        try (var web = new AnnotationConfigServletWebServerApplicationContext()) {
            web.setParent(context);
            web.register(Web.class);
            web.refresh();
            var target = URI.create("http://127.0.0.1:" + web.getWebServer().getPort() + "/v1/admin/learning-tasks");
            var request = HttpRequest.newBuilder(target).timeout(java.time.Duration.ofSeconds(10))
                    .header("Content-Type", "application/json").header("Idempotency-Key", "draft-replay")
                    .POST(HttpRequest.BodyPublishers.ofString("""
                            {"title":"旧任务","description":"正文","managementTarget":{"type":"PLATFORM"},
                             "requirements":{"confirmationRequired":true,"minimumTextLength":0,"minimumFiles":0,
                             "maximumFiles":0,"allowedFileKinds":[]},"reviewRequired":false,
                             "firstDeadline":"2026-10-17T08:00:00.123456+08:00","audience":{"accounts":{"userIds":["9"]}}}
                            """)).build();
            var client = HttpClient.newHttpClient();
            var first = client.send(request, HttpResponse.BodyHandlers.ofString());
            var replay = client.send(request, HttpResponse.BodyHandlers.ofString());
            for (var response : List.of(first, replay)) {
                assertEquals(201, response.statusCode(), response.body());
                assertEquals("/v1/admin/learning-tasks/42", response.headers().firstValue("Location").orElseThrow());
                assertEquals("\"learning-task-42-v1\"", response.headers().firstValue("ETag").orElseThrow());
                assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
                var body = context.getBean(ObjectMapper.class).readTree(response.body());
                assertEquals("42", body.path("taskId").textValue());
                assertEquals("2026-10-17T08:00:00.123456+08:00", body.path("firstDeadline").textValue());
                assertEquals(1, body.path("deadlineRevision").intValue());
            }
            assertEquals(first.body(), replay.body());
            verify(tasks).insert(any(LearningTask.class));
            verify(ledger).finish(any());
            verify(providers).textSafety(7L, "旧任务\n正文");
        }
    }
}
