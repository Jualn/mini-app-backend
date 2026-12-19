package cn.jualn.miniapp.module.audit.service.check;

import cn.jualn.miniapp.infrastructure.async.job.JobFailureClassifier;
import cn.jualn.miniapp.infrastructure.async.job.UnknownOutcomeException;
import cn.jualn.miniapp.module.audit.api.CheckMediaCommand;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import cn.jualn.miniapp.module.audit.service.media.MediaAuditTraces;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyCheckExecution;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.user.service.identity.MiniProgramIdentity;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.safety.WxMediaCheckAsyncResponse;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WechatMediaSubmissionTest {
    private static final AuditScene SCENE = AuditScene.ARTICLE;
    private static final String URL = "https://example.invalid/synthetic.png";
    private static final MybatisConfiguration SQL = new MybatisConfiguration();
    private final ContentAuditLogMapper logs = mock(ContentAuditLogMapper.class);
    private final MediaAuditTraces traces = mock(MediaAuditTraces.class);
    private final WxClient provider = mock(WxClient.class);
    private final ContentSafetyCheckExecution execution = mock(ContentSafetyCheckExecution.class);
    private final WechatAuditChecks checks = new WechatAuditChecks(provider, logs, traces, new ObjectMapper(),
            mock(AuditResultPersistenceService.class));
    private final AuditMediaJobHandler job = new AuditMediaJobHandler(checks, mock(MiniProgramIdentity.class));
    private final AuditMediaJobPayload payload = new AuditMediaJobPayload(3, SCENE, 7, URL, MediaType.IMAGE, 3, null);
    private final CheckMediaCommand command = CheckMediaCommand.builder().auditLogId(3L).auditScene(SCENE)
            .targetId(7L).mediaUrl(URL).build();

    @BeforeAll static void mappings() throws IOException {
        SQL.addMapper(ContentAuditLogMapper.class);
        String resource = "mapper/ContentAuditLogMapper.xml";
        try (var xml = WechatMediaSubmissionTest.class.getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(xml, SQL, resource, SQL.getSqlFragments()).parse();
        }
    }

    @BeforeEach void fixture() {
        ReflectionTestUtils.setField(job, "execution", execution);
        when(execution.prepare(3L)).thenReturn(3L);
        var response = new WxMediaCheckAsyncResponse();
        response.setTraceId("submitted");
        when(provider.mediaCheckAsync(any())).thenReturn(response);
    }

    private ContentAuditLog reservation(String trace) {
        return ContentAuditLog.builder().finalResult(AuditStatus.PENDING.getCode()).wxTraceId(trace).build();
    }

    @Test void existingBindingIsReusedAndAnUnknownTargetNeverCallsTheProvider() {
        when(logs.selectWechatReservation(3, SCENE.getCode(), 7))
                .thenReturn(null).thenReturn(reservation("prior"));
        assertThrows(IllegalArgumentException.class, () -> checks.doMediaCheck(command));
        assertEquals("prior", checks.doMediaCheck(command).getTraceId());
        verifyNoInteractions(provider, traces);
    }

    @Test void readFailureBeforeRemoteCallKeepsItsDatabaseClassification() {
        when(logs.selectWechatReservation(3, SCENE.getCode(), 7))
                .thenThrow(new TransientDataAccessResourceException("read failed"));
        var failure = assertThrows(TransientDataAccessResourceException.class, () -> job.handle(payload));
        assertEquals(JobFailureClassifier.Kind.RETRYABLE, new JobFailureClassifier().classify(failure).kind());
        verify(execution, never()).unknown(anyLong());
        verifyNoInteractions(provider, traces);
    }

    @Test void unrepresentableTraceIsNeverTruncatedOrStoredAsAnEmptyBinding() {
        when(logs.selectWechatReservation(3, SCENE.getCode(), 7)).thenReturn(reservation(null));
        var invalid = new WxMediaCheckAsyncResponse();
        invalid.setTraceId("x".repeat(65));
        when(provider.mediaCheckAsync(any())).thenReturn(invalid);
        assertThrows(UnknownOutcomeException.class, () -> job.handle(payload));
        verify(logs, never()).update(any(ContentAuditLog.class), any());
        verify(execution).unknown(3L);
        verifyNoInteractions(traces);
    }

    @Test void cacheIsPublishedOnlyAfterAWinningConditionalBinding() {
        when(logs.selectWechatReservation(3, SCENE.getCode(), 7)).thenReturn(reservation(null));
        when(logs.update(any(ContentAuditLog.class), any())).thenReturn(1);
        assertEquals("submitted", checks.doMediaCheck(command).getTraceId());
        ArgumentCaptor<ContentAuditLog> update = ArgumentCaptor.captor();
        ArgumentCaptor<Wrapper<ContentAuditLog>> condition = ArgumentCaptor.captor();
        var order = inOrder(provider, logs, traces);
        order.verify(provider).mediaCheckAsync(any());
        order.verify(logs).update(update.capture(), condition.capture());
        order.verify(traces).bind("submitted", 3L, SCENE, 7L);
        assertEquals("submitted", update.getValue().getWxTraceId());
        var sql = sql("update", Map.of("et", update.getValue(), "ew", condition.getValue()));
        assertTrue(sql.contains("id = ? AND target_type = ? AND target_id = ? AND audit_source = ? "
                + "AND final_result = ? AND wx_trace_id IS NULL"), sql);
    }

    @Test void racingSameTraceIsAlreadyAcceptedAndNeverRepublishesAnUnconfirmedCacheEntry() {
        when(logs.selectWechatReservation(3, SCENE.getCode(), 7))
                .thenReturn(reservation(null)).thenReturn(reservation("submitted"));
        assertEquals("submitted", checks.doMediaCheck(command).getTraceId());
        verify(provider).mediaCheckAsync(any());
        verifyNoInteractions(traces);
    }

    @Test void losingToAnotherTraceCannotSilentlySucceedOrTriggerAnotherSubmission() {
        when(logs.selectWechatReservation(3, SCENE.getCode(), 7))
                .thenReturn(reservation(null)).thenReturn(reservation("different"));
        var failure = assertThrows(UnknownOutcomeException.class, () -> job.handle(payload));
        assertEquals(JobFailureClassifier.Kind.UNKNOWN, new JobFailureClassifier().classify(failure).kind());
        verify(provider).mediaCheckAsync(any());
        verify(execution).unknown(3L);
        verifyNoInteractions(traces);
    }

    @Test void databaseOutageAfterTheCallRemainsUnknownEvenIfRecordingUnknownAlsoFails() {
        when(logs.selectWechatReservation(3, SCENE.getCode(), 7)).thenReturn(reservation(null));
        var failedWrite = new TransientDataAccessResourceException("write failed");
        var failedRecord = new TransientDataAccessResourceException("recording failed");
        when(logs.update(any(ContentAuditLog.class), any())).thenThrow(failedWrite);
        doThrow(failedRecord).when(execution).unknown(3L);
        var failure = assertThrows(UnknownOutcomeException.class, () -> job.handle(payload));
        assertSame(failedWrite, failure.getCause());
        assertArrayEquals(new Throwable[]{failedRecord}, failure.getSuppressed());
        assertEquals(JobFailureClassifier.Kind.UNKNOWN, new JobFailureClassifier().classify(failure).kind());
        verify(provider).mediaCheckAsync(any());
        verifyNoInteractions(traces);
    }

    @Test void lookupCountsExactAutomaticRowsAcrossPendingAndTerminalStatesBeforeLimiting() {
        var lookup = sql("selectWechatTraceCandidates", Map.of("wxTraceId", "opaque"));
        assertTrue(lookup.contains("WHERE audit_source = 1 AND wx_trace_id = ? "
                + "AND CAST(wx_trace_id AS BINARY) = CAST(? AS BINARY) LIMIT 2"), lookup);
        assertTrue(lookup.contains("target_type, target_id, wx_trace_id, final_result"), lookup);
        var reservation = sql("selectWechatReservation", Map.of("id", 3L, "scene", 9, "target", 7L));
        assertTrue(reservation.contains("WHERE id = ? AND audit_source = 1 AND target_type = ? AND target_id = ?"),
                reservation);
    }

    private static String sql(String method, Map<String, ?> params) {
        return SQL.getMappedStatement(ContentAuditLogMapper.class.getName() + "." + method)
                .getBoundSql(params).getSql().replaceAll("\\s+", " ").trim();
    }
}
