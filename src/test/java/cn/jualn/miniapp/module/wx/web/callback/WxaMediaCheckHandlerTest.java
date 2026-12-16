package cn.jualn.miniapp.module.wx.web.callback;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import cn.jualn.miniapp.module.audit.service.media.MediaAuditResults;
import cn.jualn.miniapp.module.audit.service.media.MediaAuditTraces;
import cn.jualn.miniapp.third.wx.config.WxAccountType;
import cn.jualn.miniapp.third.wx.config.WxProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WxaMediaCheckHandlerTest {
    private static final String KEY = RedisKeyConstant.wxAuditTrace("trace-1");
    private static final String XML = """
            <xml><MsgType>event</MsgType><Event>wxa_media_check</Event><CreateTime>1727191111</CreateTime>
            <appid>ma-app</appid><trace_id>trace-1</trace_id><version>2</version><errcode>0</errcode>
            <errmsg>ok</errmsg><result><suggest>pass</suggest></result>
            <detail><suggest>pass</suggest><strategy>first</strategy><errcode>0</errcode><label>100</label></detail>
            <detail><suggest>pass</suggest><strategy>second</strategy><errcode>0</errcode><prob>95</prob></detail></xml>
            """;
    private final ObjectMapper json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
    private final XmlMapper xml = new XmlMapper();
    private final ContentAuditLogMapper logs = mock(ContentAuditLogMapper.class);
    private final RedisService redis = mock(RedisService.class);
    private final AuditResultPersistenceService persistence = mock(AuditResultPersistenceService.class);
    private final MediaAuditTraces traces = new MediaAuditTraces(logs, redis, json);
    private final WxaMediaCheckHandler handler = new WxaMediaCheckHandler(new MediaAuditResults(traces, persistence),
            json, new WxProperties(null, new WxProperties.Ma("ma-app", null, null, null)));
    private final WxEventDispatcher router = new WxEventDispatcher(xml, Map.of("ma:event:wxa_media_check", handler));

    private ContentAuditLog row(AuditScene scene, AuditStatus status) {
        return ContentAuditLog.builder().id(3L).targetId(7L).targetType(scene.getCode())
                .wxTraceId("trace-1").finalResult(status.getCode()).build();
    }

    @Test void rejectsWrongAccountAndTypeBeforeAuditLookup() {
        assertThrows(IllegalArgumentException.class, () -> handler.handle(new WxBaseMessage()));
        assertThrows(IllegalArgumentException.class,
                () -> router.handle(WxAccountType.MA, XML.replace("ma-app", "another-app")));
        assertEquals("success", router.handle(WxAccountType.MP, XML));
        assertThrows(IllegalArgumentException.class,
                () -> router.handle(WxAccountType.MA, XML.replace("trace-1", " ")));
        verifyNoInteractions(logs, redis, persistence);
    }

    @Test void missingMediaHandlerIsNotAnUnrecognizedEvent() {
        var unconfigured = new WxEventDispatcher(xml, Map.of());
        assertThrows(IllegalStateException.class, () -> unconfigured.handle(WxAccountType.MA, XML));
        assertEquals("success", unconfigured.handle(WxAccountType.MA, XML.replace("wxa_media_check", "other")));
        assertEquals("success", unconfigured.handle(WxAccountType.MP, XML));
    }

    @Test void oldTraceAndExactSerializedEvidenceSurviveTheNewBoundary() throws Exception {
        String historical = """
                {"auditLogId":"3","auditScene":"LEARNING_TASK_MATERIAL","targetId":"7"}""";
        traces.bind("trace-1", 3L, AuditScene.LEARNING_TASK_MATERIAL, 7L);
        verify(redis).set(KEY, historical, RedisKeyConstant.WX_AUDIT_TRACE_TTL);
        when(redis.getString(KEY)).thenReturn(historical, (String) null);
        when(logs.selectWechatTraceCandidates("trace-1"))
                .thenReturn(List.of(row(AuditScene.LEARNING_TASK_MATERIAL, AuditStatus.PENDING)))
                .thenReturn(List.of(row(AuditScene.LEARNING_TASK_MATERIAL, AuditStatus.PASS)));
        var decoded = xml.readValue(XML, WxaMediaCheckMessage.class);
        when(persistence.completeMedia(3, AuditScene.LEARNING_TASK_MATERIAL, 7, "trace-1",
                AuditStatus.PASS, json.writeValueAsString(decoded), null)).thenReturn(true);
        assertEquals(2, decoded.getDetail().size());
        assertEquals(1727191111L, decoded.getCreateTime());
        assertEquals("success", router.handle(WxAccountType.MA, XML));
        var order = inOrder(logs, persistence);
        order.verify(logs).selectWechatTraceCandidates("trace-1");
        order.verify(persistence).completeMedia(3, AuditScene.LEARNING_TASK_MATERIAL, 7, "trace-1",
                AuditStatus.PASS, json.writeValueAsString(decoded), null);
        verify(redis).delete(KEY);
        // The conditionally completed row is no longer pending on redelivery.
        verifyNoMoreInteractions(logs);
        assertEquals("success", router.handle(WxAccountType.MA, XML));
        order.verify(logs).selectWechatTraceCandidates("trace-1");
        verifyNoMoreInteractions(logs, persistence);
    }

    @Test void invalidDetailsKeepTheTraceForACompleteLaterDecision() {
        when(logs.selectWechatTraceCandidates("trace-1"))
                .thenReturn(List.of(row(AuditScene.POST_EDIT, AuditStatus.PENDING)));
        when(redis.getString(KEY)).thenReturn("{\"auditLogId\":3,\"auditScene\":\"POST_EDIT\",\"targetId\":7}");
        router.handle(WxAccountType.MA, XML.replace("<errcode>0</errcode><prob>", "<errcode>1</errcode><prob>"));
        router.handle(WxAccountType.MA, XML.replace("pass", "PASS"));
        verifyNoInteractions(persistence);
        verify(redis, never()).delete(KEY);
        when(persistence.completeMedia(eq(3L), eq(AuditScene.POST_EDIT), eq(7L), eq("trace-1"),
                eq(AuditStatus.REJECT), anyString(), anyString())).thenReturn(true);
        router.handle(WxAccountType.MA, XML.replace("<result><suggest>pass", "<result><suggest>reject"));
        verify(persistence).completeMedia(eq(3L), eq(AuditScene.POST_EDIT), eq(7L), eq("trace-1"),
                eq(AuditStatus.REJECT), anyString(), eq("微信审核拒绝：suggest=reject, label=100"));
        verify(redis).delete(KEY);
    }

    @Test void legacySceneRetainsDetailFallbackAndDoesNotConsumeTraceOnFailure() {
        when(logs.selectWechatTraceCandidates("trace-1"))
                .thenReturn(List.of(row(AuditScene.COMMENT, AuditStatus.PENDING)));
        String partial = XML.replace("<result><suggest>pass</suggest></result>", "");
        when(persistence.completeMedia(eq(3L), eq(AuditScene.COMMENT), eq(7L), eq("trace-1"),
                eq(AuditStatus.PASS), anyString(), isNull())).thenThrow(new IllegalStateException("retry")).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> router.handle(WxAccountType.MA, partial));
        verify(redis, never()).delete(KEY);
        assertEquals("success", router.handle(WxAccountType.MA, partial));
        verify(redis).delete(KEY);
    }
}
