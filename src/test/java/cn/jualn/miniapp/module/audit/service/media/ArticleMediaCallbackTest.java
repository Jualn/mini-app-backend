package cn.jualn.miniapp.module.audit.service.media;

import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.candidate.ArticleCandidateAuditCallback;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import cn.jualn.miniapp.module.wx.web.callback.WxaMediaCheckMessage;
import cn.jualn.miniapp.module.wx.web.callback.WxaMediaCheckHandler;
import cn.jualn.miniapp.third.wx.config.WxProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleMediaCallbackTest {
 final ContentAuditLogMapper logs=mock(ContentAuditLogMapper.class);
 final AuditResultPersistenceService persistence=mock(AuditResultPersistenceService.class);
 final WxaMediaCheckHandler handler = new WxaMediaCheckHandler(
            new MediaAuditResults(new MediaAuditTraces(logs, mock(RedisService.class), new ObjectMapper()), persistence),
            new ObjectMapper(), new WxProperties(null, new WxProperties.Ma("synthetic", null, null, null)));
 WxaMediaCheckMessage callback(String suggest,Integer error) {
  when(logs.selectWechatTraceCandidates("synthetic-article-trace")).thenReturn(java.util.List.of(
          ContentAuditLog.builder().id(3L).targetId(7L).targetType(AuditScene.ARTICLE.getCode())
                  .wxTraceId("synthetic-article-trace").finalResult(AuditStatus.PENDING.getCode()).build()));
  var message=new WxaMediaCheckMessage(); message.setAppId("synthetic"); message.setTraceId("synthetic-article-trace"); message.setErrCode(error);
  if(suggest!=null) { var result=new WxaMediaCheckMessage.Result(); result.setSuggest(suggest); message.setResult(result); }
  return message;
 }
 @Test void missingReviewPartialPassAndProviderErrorCannotApproveAnArticleCandidate() {
  for(String suggest:new String[]{null,"unknown","review"}) handler.handle(callback(suggest,0));
  handler.handle(callback("pass",1)); handler.handle(callback("pass",null));
  var partial=callback(null,0); var detail=new WxaMediaCheckMessage.Detail(); detail.setErrCode(0); detail.setSuggest("pass"); partial.setDetail(java.util.List.of(detail)); handler.handle(partial);
  verifyNoInteractions(persistence);
 }
 @Test void definitiveResultIsPersistedButCandidateCallbackHasNoPublishingAuthority() {
  when(persistence.completeMedia(eq(3L),eq(AuditScene.ARTICLE),eq(7L),eq("synthetic-article-trace"),
          eq(AuditStatus.PASS),anyString(),isNull())).thenReturn(true);
  handler.handle(callback("pass",0));
  verify(persistence).completeMedia(eq(3L),eq(AuditScene.ARTICLE),eq(7L),eq("synthetic-article-trace"),eq(AuditStatus.PASS),anyString(),isNull());
  var candidate=new ArticleCandidateAuditCallback();
  assertSame(candidate,new cn.jualn.miniapp.config.AuditConfig().callbackRegister(java.util.List.of(candidate)).get(AuditScene.ARTICLE));
  candidate.onPass(7L,3L); candidate.onReject(7L,3L,"late");
 }
}
