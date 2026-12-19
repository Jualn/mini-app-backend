package cn.jualn.miniapp.module.article;

import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.audit.api.VideoSafetyChecks;
import cn.jualn.miniapp.module.audit.service.candidate.ArticleCandidateAuditCallback;
import cn.jualn.miniapp.module.audit.service.candidate.ArticleSafetyCheckService;

import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.user.service.identity.MiniProgramIdentity;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.safety.WxMsgSecCheckRequest;
import cn.jualn.miniapp.third.wx.dto.safety.WxMsgSecCheckResponse;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleSafetyCheckTest {
 final WxClient wx=mock(WxClient.class); final MiniProgramIdentity users=mock(MiniProgramIdentity.class);
 final AuditReservationService reservations=mock(AuditReservationService.class);
 final VideoSafetyChecks videos=mock(VideoSafetyChecks.class);
 final ContentAuditLogMapper logs=mock(ContentAuditLogMapper.class);
 final ArticleSafetyChecks checks=new ArticleSafetyCheckService(wx,users,reservations,logs,videos);
 WxMsgSecCheckResponse decision(String result) { var r=new WxMsgSecCheckResponse(); r.setErrcode(0); var info=new WxMsgSecCheckResponse.ResultInfo(); info.setSuggest(result); r.setResult(info); return r; }
 @Test void onlyExplicitCompleteProviderPassCanAuthorizeText() {
  when(users.getMiniOpenid(9L)).thenReturn("synthetic-openid");
  when(wx.msgSecCheck(any())).thenReturn(decision("pass")); assertDoesNotThrow(()->checks.text(9,"正文"));
  for(String suggest:List.of("risky","reject","review")) {
   when(wx.msgSecCheck(any())).thenReturn(decision(suggest)); var failure=assertThrows(ContractProblemException.class,()->checks.text(9,"正文"));
   assertEquals("review".equals(suggest)?503:409,failure.getStatus().value());
  }
  var incomplete=decision("pass"); incomplete.setErrcode(null); when(wx.msgSecCheck(any())).thenReturn(incomplete);
  assertEquals(503,assertThrows(ContractProblemException.class,()->checks.text(9,"正文")).getStatus().value());
  var contradictory=decision("pass"); var detail=new WxMsgSecCheckResponse.DetailInfo(); detail.setErrcode(0); detail.setSuggest("risky"); contradictory.setDetail(List.of(detail)); when(wx.msgSecCheck(any())).thenReturn(contradictory);
  assertEquals(503,assertThrows(ContractProblemException.class,()->checks.text(9,"正文")).getStatus().value());
 }
 @Test void keywordNoHitRequiresRawProviderStructureVerification() {
  when(users.getMiniOpenid(9L)).thenReturn("synthetic-openid");
  var response=decision("pass");
  var keyword=new WxMsgSecCheckResponse.DetailInfo();
  keyword.setStrategy("keyword");
  keyword.setErrcode(0);
  var model=new WxMsgSecCheckResponse.DetailInfo();
  model.setStrategy("content_model");
  model.setErrcode(0);
  model.setSuggest("pass");
  response.setDetail(List.of(keyword,model));
  when(wx.msgSecCheck(any())).thenReturn(response);

  assertEquals(503,assertThrows(ContractProblemException.class,()->checks.text(9,"分类")).getStatus().value());
  response.setVerifiedEmptyKeywordPassStructure(true);
  assertDoesNotThrow(()->checks.text(9,"分类"));
 }
 @Test void missingTrustedIdentityAndLostProviderResponseFailClosed() {
  assertEquals(503,assertThrows(ContractProblemException.class,()->checks.text(9,"正文")).getStatus().value()); verifyNoInteractions(wx);
  when(users.getMiniOpenid(9L)).thenReturn("synthetic-openid");
  when(wx.msgSecCheck(any())).thenThrow(ContractProblemException.externalServiceUnavailable("Synthetic lost response"));
  assertEquals(503,assertThrows(ContractProblemException.class,()->checks.text(9,"正文")).getStatus().value());
 }
 @Test void missingIdentityAndTextProviderFailureHaveDistinctPublicDetails() {
     when(users.getMiniOpenid(9L)).thenThrow(ContractProblemException.notFound("用户不存在"));
     assertUnavailableDetail("text-identity-required", "A linked WeChat Mini Program identity is required for text safety checks. Check the account binding and try again.", () -> checks.text(9, "synthetic text"));
     verifyNoInteractions(wx);

     doReturn("synthetic-openid").when(users).getMiniOpenid(9L);
     when(wx.msgSecCheck(any())).thenThrow(
             ContractProblemException.dependencyUnavailable("/problems/external-service-error","external","wechat","synthetic provider diagnostics"));
     assertUnavailableDetail("text-provider-unavailable", "The WeChat text safety request failed. Try again later or contact support if the problem persists.", () -> checks.text(9, "synthetic text"));
     doReturn(decision("review")).when(wx).msgSecCheck(any());
     assertUnavailableDetail("text-review-required", "The WeChat text safety decision requires review. Check the submitted text before trying again.", () -> checks.text(9, "synthetic text"));
 }

 private void assertUnavailableDetail(String reason, String expected, org.junit.jupiter.api.function.Executable action) {
     var problem = assertThrows(ContractProblemException.class, action);
     assertEquals(503, problem.getStatus().value());
     assertEquals("/problems/content-safety-check-unavailable", problem.getType());
     assertEquals(reason, problem.getSafetyCheckReason());
     assertEquals(expected, problem.getMessage());
 }

 @Test void boundedTextChecksPreserveAllUnicodeCodePoints() {
  when(users.getMiniOpenid(9L)).thenReturn("synthetic-openid"); when(wx.msgSecCheck(any())).thenReturn(decision("pass"));
  String content="😀".repeat(2005); checks.text(9,content);
  var capture=org.mockito.ArgumentCaptor.forClass(WxMsgSecCheckRequest.class); verify(wx,times(2)).msgSecCheck(capture.capture());
  assertEquals(content,capture.getAllValues().stream().map(WxMsgSecCheckRequest::getContent).collect(java.util.stream.Collectors.joining()));
  assertTrue(capture.getAllValues().stream().allMatch(r->r.getContent().codePointCount(0,r.getContent().length())<=2000));
 }
 @Test void videoIsNotApprovedByImageOrTextChecksAndLateCallbacksCannotPublish() {
  var video=AttachmentMetadata.builder().kind("VIDEO").verified(true).objectKey("article/retained/video").build();
  doThrow(ArticleSafetyChecks.unavailable()).when(videos).requirePassed(video,9L);
  assertEquals(503,assertThrows(ContractProblemException.class,()->checks.media(9,1,List.of(video))).getStatus().value()); verifyNoInteractions(reservations,wx);
  var callback=new ArticleCandidateAuditCallback(); assertDoesNotThrow(()->callback.onPass(1L,2L)); assertDoesNotThrow(()->callback.onReject(1L,2L,"late"));
 }
 @Test void imageAuditRequiresVerifiedMediaAndMatchingPassedAudit() {
  var image=AttachmentMetadata.builder().kind("IMAGE").verified(true).objectKey("article/retained/image").build();
  var unverified=AttachmentMetadata.builder().kind("IMAGE").verified(false).objectKey("article/retained/image").build();
  assertUnavailableDetail("image-not-verified", "One or more images have not passed attachment verification. Check their upload status.", () -> checks.media(9,1,List.of(unverified)));
  verifyNoInteractions(reservations);

  assertUnavailableDetail("image-submission-unavailable", "The image safety checks could not be registered. Try again later or contact support if the problem persists.", () -> checks.media(9,1,List.of(image)));
  verify(reservations).reserveAuditLogs(any());
  when(reservations.reserveAuditLogs(any())).thenReturn(AuditReservationResult.builder()
      .mediaItems(List.of(AuditReservationResult.MediaItem.builder().auditLogId(17L).build())).build());
  when(logs.selectPublicationAuditStates(List.of(17L))).thenReturn(List.of(ContentAuditLog.builder().targetId(2L)
      .targetType(AuditScene.ARTICLE.getCode()).finalResult(AuditStatus.PASS.getCode()).build()));
  assertUnavailableDetail("image-status-unavailable", "The image safety records are missing or do not match this publication request. Contact support with the request reference.", () -> checks.media(9,1,List.of(image)));
  when(logs.selectPublicationAuditStates(List.of(17L))).thenReturn(List.of(ContentAuditLog.builder().targetId(1L)
      .targetType(AuditScene.ARTICLE.getCode()).finalResult(AuditStatus.PASS.getCode()).build()));
  assertDoesNotThrow(()->checks.media(9,1,List.of(image)));
 }
 @Test void multipleImagesWaitForTheLastCallbackPastTheOldClientDeadline() {
     var first = AttachmentMetadata.builder().kind("IMAGE").verified(true)
             .objectKey("article/retained/first").url("https://example.org/first.png").build();
     var second = AttachmentMetadata.builder().kind("IMAGE").verified(true)
             .objectKey("article/retained/second").url("https://example.org/second.png").build();
     var ids = List.of(17L, 18L);
     when(reservations.reserveAuditLogs(any())).thenReturn(AuditReservationResult.builder()
             .mediaItems(ids.stream().map(id -> AuditReservationResult.MediaItem.builder().auditLogId(id).build()).toList())
             .build());
     var passed = ContentAuditLog.builder().targetId(1L).targetType(AuditScene.ARTICLE.getCode())
             .finalResult(AuditStatus.PASS.getCode()).build();
     var pending = ContentAuditLog.builder().targetId(1L).targetType(AuditScene.ARTICLE.getCode())
             .finalResult(AuditStatus.PENDING.getCode()).build();
     long started = System.nanoTime();
     when(logs.selectPublicationAuditStates(ids)).thenAnswer(call -> System.nanoTime() - started >= Duration.ofSeconds(13).toNanos()
             ? List.of(passed, passed)
             : List.of(passed, pending));

     assertTimeoutPreemptively(Duration.ofSeconds(20), () -> checks.media(9, 1, List.of(first, second)));
     verify(reservations).reserveAuditLogs(any());
     verify(logs, atLeast(2)).selectPublicationAuditStates(ids);
 }

}
