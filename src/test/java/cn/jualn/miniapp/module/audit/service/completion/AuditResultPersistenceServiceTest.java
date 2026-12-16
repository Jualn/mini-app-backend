package cn.jualn.miniapp.module.audit.service.completion;

import cn.jualn.miniapp.infrastructure.async.outbox.OutboxService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.entity.ContentSafetyReview;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditResultPersistenceServiceTest {
    @Test
    void versionedUnknownMediaStillRecordsEvidenceUnderTheFullGuardWithoutBecomingTerminal() {
        var sql = new MybatisConfiguration();
        sql.addMapper(ContentAuditLogMapper.class);
        var mapper = mock(ContentAuditLogMapper.class);
        var outbox = mock(OutboxService.class);
        var reviews = mock(ContentSafetyReviewService.class);
        var service = new AuditResultPersistenceService(mapper, outbox);
        ReflectionTestUtils.setField(service, "reviews", reviews);
        when(reviews.forCheck(10L)).thenReturn(new ContentSafetyReview());
        when(mapper.update(any(ContentAuditLog.class), any())).thenReturn(1);
        String observation = "{\"errCode\":1,\"result\":{\"suggest\":\"pass\"}}";
        assertTrue(service.completeMedia(10L, AuditScene.COMMENT, 20L, "trace",
                AuditStatus.PASS, observation, null));

        ArgumentCaptor<ContentAuditLog> update = ArgumentCaptor.captor();
        ArgumentCaptor<Wrapper<ContentAuditLog>> guard = ArgumentCaptor.captor();
        verify(mapper).update(update.capture(), guard.capture());
        assertEquals(AuditStatus.PENDING.getCode(), update.getValue().getFinalResult());
        assertEquals(observation, update.getValue().getWxDetail());
        var updateSql = sql.getMappedStatement(ContentAuditLogMapper.class.getName() + ".update")
                .getBoundSql(Map.of("et", update.getValue(), "ew", guard.getValue()))
                .getSql().replaceAll("\\s+", " ");
        assertTrue(updateSql.contains("id = ? AND target_type = ? AND target_id = ? AND final_result = ? "
                + "AND audit_source = ? AND wx_trace_id = ?"), updateSql);
        verify(reviews).observe(10L, observation);
        verify(outbox).append(eq("audit.completed"), eq(1), nullable(String.class), eq("audit-log"), eq("10"),
                any(AuditCompletedEventPayload.class));
    }

    @Test
    void appendsOutboxOnlyForWinningPendingTransition() {
        ContentAuditLogMapper mapper = mock(ContentAuditLogMapper.class);
        OutboxService outbox = mock(OutboxService.class);
        when(mapper.update(any(ContentAuditLog.class), any())).thenReturn(1);
        AuditResultPersistenceService service = new AuditResultPersistenceService(mapper, outbox);

        boolean completed = service.completeText(10L, AuditScene.COMMENT, 20L, "trace",
                AuditStatus.PASS, "{}", null);

        assertTrue(completed);
        verify(outbox).append(eq("audit.completed"), eq(1), nullable(String.class), eq("audit-log"), eq("10"),
                any(AuditCompletedEventPayload.class));
    }

    @Test
    void duplicateResultDoesNotCreateAnotherEvent() {
        ContentAuditLogMapper mapper = mock(ContentAuditLogMapper.class);
        OutboxService outbox = mock(OutboxService.class);
        when(mapper.update(any(ContentAuditLog.class), any())).thenReturn(0);
        AuditResultPersistenceService service = new AuditResultPersistenceService(mapper, outbox);

        boolean completed = service.completeText(10L, AuditScene.COMMENT, 20L, "trace",
                AuditStatus.PASS, "{}", null);

        assertFalse(completed);
        verify(outbox, never()).append(any(), eq(1), any(), any(), any(), any());
    }
}
