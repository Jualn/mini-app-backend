package cn.jualn.miniapp.module.audit.service.completion;

import cn.jualn.miniapp.infrastructure.async.outbox.OutboxService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.entity.ContentSafetyReview;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import java.io.IOException;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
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
    void versionedUnknownMediaStillRecordsEvidenceUnderTheFullGuardWithoutBecomingTerminal() throws IOException {
        var sql = new MybatisConfiguration();
        String resource = "mapper/ContentAuditLogMapper.xml";
        try (var xml = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(xml, sql, resource, sql.getSqlFragments()).parse();
        }
        var mapper = mock(ContentAuditLogMapper.class);
        var outbox = mock(OutboxService.class);
        var reviews = mock(ContentSafetyReviewService.class);
        var service = new AuditResultPersistenceService(mapper, outbox);
        ReflectionTestUtils.setField(service, "reviews", reviews);
        when(reviews.forCheck(10L)).thenReturn(new ContentSafetyReview());
        when(mapper.completeWechatMedia(any())).thenReturn(1);
        String observation = "{\"errCode\":1,\"result\":{\"suggest\":\"pass\"}}";
        assertTrue(service.completeMedia(10L, AuditScene.COMMENT, 20L, "trace",
                AuditStatus.PASS, observation, null));

        ArgumentCaptor<ContentAuditLog> update = ArgumentCaptor.captor();
        verify(mapper).completeWechatMedia(update.capture());
        assertEquals(10L, update.getValue().getId());
        assertEquals(AuditScene.COMMENT.getCode(), update.getValue().getTargetType());
        assertEquals(20L, update.getValue().getTargetId());
        assertEquals("trace", update.getValue().getWxTraceId());
        assertEquals(AuditStatus.PENDING.getCode(), update.getValue().getFinalResult());
        assertEquals(observation, update.getValue().getWxDetail());
        var updateSql = sql.getMappedStatement(ContentAuditLogMapper.class.getName() + ".completeWechatMedia")
                .getBoundSql(update.getValue())
                .getSql().replaceAll("\\s+", " ");
        assertTrue(updateSql.contains("SET wx_result = ?, wx_detail = ?, final_result = ? "
                + "WHERE id = ? AND target_type = ? AND target_id = ? AND final_result = 0 "
                + "AND audit_source = 1 AND wx_trace_id = ? "
                + "AND CAST(wx_trace_id AS BINARY) = CAST(? AS BINARY)"), updateSql);
        var noDetailSql = sql.getMappedStatement(ContentAuditLogMapper.class.getName() + ".completeWechatMedia")
                .getBoundSql(ContentAuditLog.builder().build()).getSql();
        assertFalse(noDetailSql.contains("wx_detail"), noDetailSql);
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
