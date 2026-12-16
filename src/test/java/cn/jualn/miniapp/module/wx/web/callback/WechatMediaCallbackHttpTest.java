package cn.jualn.miniapp.module.wx.web.callback;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.config.WebClientConfig;
import cn.jualn.miniapp.infrastructure.async.outbox.OutboxEvent;
import cn.jualn.miniapp.infrastructure.async.outbox.OutboxMapper;
import cn.jualn.miniapp.infrastructure.async.outbox.OutboxService;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.completion.AuditCompletedEventPayload;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import cn.jualn.miniapp.module.audit.service.media.MediaAuditResults;
import cn.jualn.miniapp.module.audit.service.media.MediaAuditTraces;
import cn.jualn.miniapp.third.wx.config.WxProperties;
import cn.jualn.miniapp.third.wx.crypto.WXBizMsgCrypt;
import cn.jualn.miniapp.third.wx.crypto.WxSignatureService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real protocol, MVC, cache adapter and transactional proxy; synthetic provider, JDBC, mappers and Redis. */
class WechatMediaCallbackHttpTest {
    private static final String PATH = "/v1/wx/ma/callback";
    private static final String KEY = RedisKeyConstant.wxAuditTrace("trace-1");
    private static final String TOKEN = "synthetic-token";
    private static final String AES = "A".repeat(43);
    private static final String SIGNATURE = DigestUtils.sha1Hex("1nonce" + TOKEN);
    private static final String CACHE = """
            {"auditLogId":"3","auditScene":"ARTICLE","targetId":"7"}""";
    private static final String XML = """
            <xml><MsgType>event</MsgType><Event>wxa_media_check</Event><appid>ma-app</appid>
            <trace_id>trace-1</trace_id><errcode>0</errcode><result><suggest>pass</suggest></result></xml>""";
    private final ContentAuditLogMapper logs = mock(ContentAuditLogMapper.class);
    private final OutboxMapper outbox = mock(OutboxMapper.class);
    private final Connection connection = mock(Connection.class);
    private final RedisTemplate<String, Object> redis = mock();
    private final ValueOperations<String, Object> values = mock();
    private final ObjectMapper json = spy(new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder()));
    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        var source = mock(DataSource.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        var tx = new TransactionInterceptor();
        tx.setTransactionManager(new DataSourceTransactionManager(source));
        tx.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var appender = new ProxyFactory(new OutboxService(outbox, json));
        appender.addAdvice(tx);
        var proxy = new ProxyFactory(new AuditResultPersistenceService(logs, (OutboxService) appender.getProxy()));
        proxy.addAdvice(tx);
        when(outbox.insert(any())).thenReturn(1);
        when(redis.opsForValue()).thenReturn(values);
        var traces = new MediaAuditTraces(logs, new RedisService(redis, json), json);
        var results = new MediaAuditResults(traces, (AuditResultPersistenceService) proxy.getProxy());
        var config = new WxProperties(null, new WxProperties.Ma("ma-app", null, TOKEN, AES));
        var dispatcher = new WxEventDispatcher(new WebClientConfig().xmlMapper(),
                Map.of("ma:event:wxa_media_check", new WxaMediaCheckHandler(results, json, config)));
        var protocol = new WxCallbackProtocol(config, dispatcher, new WxSignatureService());
        mvc = MockMvcBuilders.standaloneSetup(new WxCallbackController(protocol)).build();
    }

    private void postCallback(String body, String expected) throws Exception {
        mvc.perform(post(PATH).param("signature", SIGNATURE).param("timestamp", "1").param("nonce", "nonce")
                        .contentType(MediaType.APPLICATION_XML).content(body))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string(expected));
    }

    private ContentAuditLog row(AuditStatus status) {
        return ContentAuditLog.builder().id(3L).targetType(AuditScene.ARTICLE.getCode()).targetId(7L)
                .wxTraceId("trace-1").finalResult(status.getCode()).build();
    }

    private void verifyNoCompletion() {
        verify(logs, never()).completeWechatMedia(any());
        verify(logs, never()).update(any(ContentAuditLog.class), any());
        verifyNoInteractions(outbox);
    }

    @Test void invalidAccountMissingTraceOrBadSignatureNeverReachAudit() throws Exception {
        postCallback(XML.replace("ma-app", "other"), "FAIL");
        postCallback(XML.replace("trace-1", " "), "FAIL");
        postCallback(XML.replace("trace-1", "x".repeat(65)), "FAIL");
        mvc.perform(post(PATH).param("signature", "bad").param("timestamp", "1").param("nonce", "nonce")
                .contentType(MediaType.APPLICATION_XML).content(XML))
                .andExpect(status().isOk()).andExpect(content().string("FAIL"));
        verifyNoInteractions(logs, values, outbox);
    }

    @Test void incompleteCandidateNeedsARealBindingAndNeverApprovesTheTarget() throws Exception {
        when(values.get(KEY)).thenReturn(CACHE);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of())
                .thenReturn(List.of(row(AuditStatus.PENDING)));
        String partial = XML.replace("pass", "review");
        postCallback(partial, "FAIL");
        postCallback(partial, "success");
        verify(logs, times(2)).selectWechatTraceCandidates("trace-1");
        verify(redis, never()).delete(KEY);
        verifyNoCompletion();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void lookupOutageAndEarlyArrivalAreNotCompletionButLaterDeliveryCanWin(boolean cached) throws Exception {
        if (cached) {
            when(values.get(KEY)).thenReturn(CACHE);
        }
        when(logs.selectWechatTraceCandidates("trace-1"))
                .thenThrow(new DataAccessResourceFailureException("synthetic outage"))
                .thenReturn(List.of()).thenReturn(List.of(row(AuditStatus.PENDING)))
                .thenReturn(List.of(row(AuditStatus.PASS)));
        when(logs.completeWechatMedia(any())).thenReturn(1);
        postCallback(XML, "FAIL");
        postCallback(XML, "FAIL");
        verifyNoCompletion();
        verify(redis, never()).delete(KEY);
        postCallback(XML, "success");
        postCallback(XML, "success");
        verify(logs, times(4)).selectWechatTraceCandidates("trace-1");
        verify(logs).completeWechatMedia(any());
        verify(connection).commit();
        ArgumentCaptor<OutboxEvent> event = ArgumentCaptor.captor();
        verify(outbox).insert(event.capture());
        assertEquals("audit.completed", event.getValue().getTopic());
        assertEquals(1, event.getValue().getSchemaVersion());
        assertEquals("audit-log", event.getValue().getAggregateType());
        assertEquals("3", event.getValue().getAggregateId());
        assertEquals(new AuditCompletedEventPayload(3L, AuditScene.ARTICLE, 7L, true, null),
                json.readValue(event.getValue().getPayload(), AuditCompletedEventPayload.class));
        verifyNoMoreInteractions(outbox);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ambiguousCaseFoldedAndUnrecognizedRecordsAreNeverSelectedArbitrarily(boolean cached) throws Exception {
        if (cached) {
            when(values.get(KEY)).thenReturn(CACHE);
        }
        var pending = row(AuditStatus.PENDING);
        var other = row(AuditStatus.REJECT);
        other.setId(4L);
        var otherPending = row(AuditStatus.PENDING);
        otherPending.setId(5L);
        var wrongCase = row(AuditStatus.PASS);
        wrongCase.setWxTraceId("TRACE-1");
        var wrongSpace = row(AuditStatus.PENDING);
        wrongSpace.setWxTraceId("trace-1 ");
        var badScene = row(AuditStatus.PENDING);
        badScene.setTargetType(99);
        var badStatus = row(AuditStatus.PENDING);
        badStatus.setFinalResult(99);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(pending, other))
                .thenReturn(List.of(pending, otherPending)).thenReturn(List.of(wrongSpace))
                .thenReturn(List.of(wrongCase)).thenReturn(List.of(badScene)).thenReturn(List.of(badStatus));
        for (int i = 0; i < 6; i++) {
            postCallback(XML, "FAIL");
        }
        verify(logs, times(6)).selectWechatTraceCandidates("trace-1");
        verifyNoCompletion();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"auditLogId\":4,\"auditScene\":\"ARTICLE\",\"targetId\":7}",
            "{\"auditLogId\":3,\"auditScene\":\"POST\",\"targetId\":7}",
            "{\"auditLogId\":3,\"auditScene\":\"ARTICLE\",\"targetId\":8}"
    })
    void conflictingHintIsEvictedBeforeAnyWriteAndNeverRedirectsThisDelivery(String stale) throws Exception {
        when(values.get(KEY)).thenReturn(stale);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(row(AuditStatus.PENDING)));
        postCallback(XML, "FAIL");
        postCallback(XML.replace("pass", "review"), "FAIL");
        verify(logs, times(2)).selectWechatTraceCandidates("trace-1");
        verify(redis, times(2)).delete(KEY);
        verifyNoCompletion();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{bad", "{\"auditLogId\":3}", "{\"auditLogId\":3,\"auditScene\":\"ARTICLE\"}"})
    void malformedOrIncompleteCacheCannotOverrideTheDatabase(String value) throws Exception {
        when(values.get(KEY)).thenReturn(value);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(row(AuditStatus.PENDING)));
        when(logs.completeWechatMedia(any())).thenReturn(1);
        postCallback(XML, "success");
        verify(logs).selectWechatTraceCandidates("trace-1");
        verify(connection).commit();
        verify(outbox).insert(any());
    }

    @Test void cacheOutageCannotEraseACommittedObservation() throws Exception {
        when(values.get(KEY)).thenThrow(new IllegalStateException("read unavailable"));
        when(redis.delete(KEY)).thenThrow(new IllegalStateException("delete unavailable"));
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(row(AuditStatus.PENDING)));
        when(logs.completeWechatMedia(any())).thenReturn(1);
        postCallback(XML, "success");
        var order = inOrder(logs, outbox, connection, redis);
        order.verify(logs).selectWechatTraceCandidates("trace-1");
        order.verify(logs).completeWechatMedia(any());
        order.verify(outbox).insert(any());
        order.verify(connection).commit();
        order.verify(redis).delete(KEY);
    }

    @Test void zeroRowsCannotRedirectToAnotherTargetOrMaskAnUnresolvedWrite() throws Exception {
        when(values.get(KEY)).thenReturn(CACHE);
        var pending = List.of(row(AuditStatus.PENDING));
        var other = row(AuditStatus.PASS);
        other.setTargetId(8L);
        when(logs.selectWechatTraceCandidates("trace-1"))
                .thenReturn(pending).thenReturn(List.of())
                .thenReturn(pending).thenReturn(pending)
                .thenReturn(pending).thenReturn(List.of(other));
        postCallback(XML, "FAIL");
        postCallback(XML, "FAIL");
        postCallback(XML, "FAIL");
        verify(logs, times(6)).selectWechatTraceCandidates("trace-1");
        verify(logs, times(3)).completeWechatMedia(any());
        verify(redis).delete(KEY);
        verifyNoInteractions(outbox);
    }

    @Test void recheckOutageOrAmbiguousTerminalRowsCannotProveADuplicate() throws Exception {
        when(values.get(KEY)).thenReturn(CACHE);
        var pending = List.of(row(AuditStatus.PENDING));
        var other = row(AuditStatus.PASS);
        other.setId(4L);
        when(logs.selectWechatTraceCandidates("trace-1"))
                .thenReturn(pending).thenThrow(new DataAccessResourceFailureException("recheck unavailable"))
                .thenReturn(pending).thenReturn(List.of(row(AuditStatus.PASS), other));
        postCallback(XML, "FAIL");
        postCallback(XML, "FAIL");
        verify(logs, times(4)).selectWechatTraceCandidates("trace-1");
        verify(logs, times(2)).completeWechatMedia(any());
        verify(redis, never()).delete(KEY);
        verifyNoInteractions(outbox);
    }

    @Test void encryptedDuplicateWithZeroRowsRequiresSameTerminalIdentity() throws Exception {
        var envelope = new WXBizMsgCrypt(TOKEN, AES, "ma-app").encryptMsg(XML, "1", "nonce")
                .replace("<xml>", "<xml><ToUserName>synthetic</ToUserName>");
        var signature = new WebClientConfig().xmlMapper().readTree(envelope).path("MsgSignature").asText();
        when(values.get(KEY)).thenReturn(CACHE);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(row(AuditStatus.PENDING)))
                .thenReturn(List.of(row(AuditStatus.REJECT)));
        mvc.perform(post(PATH).param("encrypt_type", "aes").param("msg_signature", signature)
                        .param("timestamp", "1").param("nonce", "nonce")
                        .contentType(MediaType.APPLICATION_XML).content(envelope))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("success"));
        var order = inOrder(logs, redis);
        order.verify(logs).selectWechatTraceCandidates("trace-1");
        order.verify(logs).completeWechatMedia(any());
        order.verify(logs).selectWechatTraceCandidates("trace-1");
        order.verify(redis).delete(KEY);
        verifyNoInteractions(outbox);
    }

    @Test void evidenceFailureIsNotReplacedWithAnEmptyObject() throws Exception {
        doThrow(new JsonProcessingException("synthetic") {}).when(json).writeValueAsString(isA(WxaMediaCheckMessage.class));
        postCallback(XML, "FAIL");
        verifyNoInteractions(logs, values, outbox);
    }

    @Test void failedOutboxRequestsRollbackAndKeepsTheBinding() throws Exception {
        when(values.get(KEY)).thenReturn(CACHE);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(row(AuditStatus.PENDING)));
        when(logs.completeWechatMedia(any())).thenReturn(1);
        when(outbox.insert(any())).thenThrow(new DataAccessResourceFailureException("outbox unavailable"));
        postCallback(XML, "FAIL");
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(redis, never()).delete(KEY);
    }

    @Test void failedConditionalWriteCannotBeAcknowledgedOrEvictTheBinding() throws Exception {
        when(values.get(KEY)).thenReturn(CACHE);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(row(AuditStatus.PENDING)));
        when(logs.completeWechatMedia(any()))
                .thenThrow(new DataAccessResourceFailureException("write unavailable"));
        postCallback(XML, "FAIL");
        verify(connection).rollback();
        verify(redis, never()).delete(KEY);
        verifyNoInteractions(outbox);
    }

    @Test void uncertainCommitDoesNotRemoveTheTrace() throws Exception {
        when(values.get(KEY)).thenReturn(CACHE);
        when(logs.selectWechatTraceCandidates("trace-1")).thenReturn(List.of(row(AuditStatus.PENDING)));
        when(logs.completeWechatMedia(any())).thenReturn(1);
        doThrow(new SQLException("synthetic lost commit response")).when(connection).commit();
        postCallback(XML, "FAIL");
        verify(connection).commit();
        verify(redis, never()).delete(KEY);
    }
}
