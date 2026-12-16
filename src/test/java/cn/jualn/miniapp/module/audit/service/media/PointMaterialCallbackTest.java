package cn.jualn.miniapp.module.audit.service.media;

import cn.jualn.miniapp.config.AuditConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import cn.jualn.miniapp.module.media.service.points.PointMaterialAuditCallback;
import cn.jualn.miniapp.module.wx.web.callback.WxaMediaCheckMessage;
import cn.jualn.miniapp.module.wx.web.callback.WxaMediaCheckHandler;
import cn.jualn.miniapp.third.wx.config.WxProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PointMaterialCallbackTest {
    final ContentAuditLogMapper logs = mock(ContentAuditLogMapper.class);
    final AuditResultPersistenceService persistence = mock(AuditResultPersistenceService.class);
    final WxaMediaCheckHandler handler = new WxaMediaCheckHandler(
            new MediaAuditResults(new MediaAuditTraces(logs, mock(RedisService.class), new ObjectMapper()), persistence),
            new ObjectMapper(), new WxProperties(null, new WxProperties.Ma("synthetic", null, null, null)));

    WxaMediaCheckMessage callback(String suggest, Integer error) {
        when(logs.selectWechatTraceCandidates("synthetic-points-trace")).thenReturn(List.of(
                ContentAuditLog.builder().id(3L).targetId(7L).targetType(AuditScene.POINTS_MATERIAL.getCode())
                        .wxTraceId("synthetic-points-trace").finalResult(AuditStatus.PENDING.getCode()).build()));
        var message = new WxaMediaCheckMessage(); message.setAppId("synthetic");
        message.setTraceId("synthetic-points-trace");
        message.setErrCode(error);
        if (suggest != null) {
            var result = new WxaMediaCheckMessage.Result(); result.setSuggest(suggest); message.setResult(result);
        }
        return message;
    }

    @Test void incompleteOrProviderErrorNeverApprovesAnImage() {
        for (String suggest : new String[]{null, "unknown", "review"}) handler.handle(callback(suggest, 0));
        handler.handle(callback("pass", 1));
        handler.handle(callback("pass", null));
        var inconsistent = callback("pass", 0);
        var detail = new WxaMediaCheckMessage.Detail(); detail.setErrCode(0); detail.setSuggest("risky");
        inconsistent.setDetail(List.of(detail)); handler.handle(inconsistent);
        verifyNoInteractions(persistence);
    }

    @Test void explicitPassAndRejectionUseThePrivatePointsScene() {
        when(persistence.completeMedia(eq(3L), eq(AuditScene.POINTS_MATERIAL), eq(7L), eq("synthetic-points-trace"),
                any(AuditStatus.class), anyString(), nullable(String.class))).thenReturn(true);
        handler.handle(callback("pass", 0));
        verify(persistence).completeMedia(eq(3L), eq(AuditScene.POINTS_MATERIAL), eq(7L), eq("synthetic-points-trace"), eq(AuditStatus.PASS), anyString(), isNull());
        handler.handle(callback("risky", 0));
        verify(persistence).completeMedia(eq(3L), eq(AuditScene.POINTS_MATERIAL), eq(7L), eq("synthetic-points-trace"), eq(AuditStatus.REJECT), anyString(), anyString());
        var callback = new PointMaterialAuditCallback();
        assertSame(callback, new AuditConfig().callbackRegister(List.of(callback)).get(AuditScene.POINTS_MATERIAL));
    }
}
