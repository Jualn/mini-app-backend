package cn.jualn.miniapp.module.audit.service.media;

import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import cn.jualn.miniapp.module.wx.web.callback.WxaMediaCheckMessage;
import cn.jualn.miniapp.module.wx.web.callback.WxaMediaCheckHandler;
import cn.jualn.miniapp.third.wx.config.WxProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProfileMediaCallbackTest {
    private final ContentAuditLogMapper logs = mock(ContentAuditLogMapper.class);
    private final AuditResultPersistenceService persistence = mock(AuditResultPersistenceService.class);
    private final WxaMediaCheckHandler handler = new WxaMediaCheckHandler(
            new MediaAuditResults(new MediaAuditTraces(logs, mock(RedisService.class), new ObjectMapper()), persistence),
            new ObjectMapper(), new WxProperties(null, new WxProperties.Ma("synthetic", null, null, null)));
    private WxaMediaCheckMessage callback(String suggest, Integer error) {
        when(logs.selectWechatTraceCandidates("synthetic-trace")).thenReturn(java.util.List.of(
                ContentAuditLog.builder().id(3L).targetId(7L).targetType(AuditScene.USER_AVATAR.getCode())
                        .wxTraceId("synthetic-trace").finalResult(AuditStatus.PENDING.getCode()).build()));
        var message = new WxaMediaCheckMessage(); message.setAppId("synthetic"); message.setTraceId("synthetic-trace"); message.setErrCode(error);
        if (suggest != null) { var result = new WxaMediaCheckMessage.Result(); result.setSuggest(suggest); message.setResult(result); }
        return message;
    }
    @Test void missingUnknownReviewOrProviderErrorAreNotDefinitiveDecisions() {
        for (String suggest : new String[]{null, "unknown", "review"}) handler.handle(callback(suggest, 0));
        handler.handle(callback("pass", 1)); handler.handle(callback("pass", null));
        verifyNoInteractions(persistence);
    }
    @Test void authoritativeResultUsesExistingAuditPersistenceAndOutboxBoundary() {
        when(persistence.completeMedia(eq(3L), eq(AuditScene.USER_AVATAR), eq(7L), eq("synthetic-trace"),
                any(AuditStatus.class), anyString(), nullable(String.class))).thenReturn(true);
        handler.handle(callback("pass", 0));
        verify(persistence).completeMedia(eq(3L), eq(AuditScene.USER_AVATAR), eq(7L), eq("synthetic-trace"), eq(AuditStatus.PASS), anyString(), isNull());
        handler.handle(callback("risky", 0));
        verify(persistence).completeMedia(eq(3L), eq(AuditScene.USER_AVATAR), eq(7L), eq("synthetic-trace"), eq(AuditStatus.REJECT), anyString(), anyString());
    }
    @Test void partialDetailPassDoesNotStandInForAnOverallDecision() {
        var message = callback(null, 0); var detail = new WxaMediaCheckMessage.Detail();
        detail.setErrCode(0); detail.setSuggest("pass"); message.setDetail(java.util.List.of(detail));
        handler.handle(message); verifyNoInteractions(persistence);
    }
}
