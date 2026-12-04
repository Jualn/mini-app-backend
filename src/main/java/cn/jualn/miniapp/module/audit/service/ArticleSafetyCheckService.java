package cn.jualn.miniapp.module.audit.service;

import cn.jualn.miniapp.common.enums.*;
import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.module.audit.enums.AuditScene;
import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.module.article.service.ArticleSafetyChecks;
import cn.jualn.miniapp.module.audit.bo.AuditReserveBO;
import cn.jualn.miniapp.module.audit.enums.AuditStatus;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckRequest;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.reactive.function.client.WebClientException;

@Slf4j
@Service @RequiredArgsConstructor
public class ArticleSafetyCheckService implements ArticleSafetyChecks {
    private static final long IMAGE_AUDIT_WAIT_NANOS = TimeUnit.SECONDS.toNanos(40);
    private static final long IMAGE_AUDIT_POLL_NANOS = TimeUnit.MILLISECONDS.toNanos(250);

    private final WxClient wx;
    private final UserWechatIdentityService users;
    private final AuditReservationService reservations;
    private final ContentAuditLogMapper logs;
    private final VideoSafetyChecks videoSafety;


    @Override @Transactional(propagation=Propagation.NEVER)
    public void text(long authenticatedAccountId,String content) {
        if(content==null || content.isBlank()) return;
        try {
            // Existing admin sessions are issued against user_profile; the trusted session supplies this account ID.
            String openid=users.getMiniOpenid(authenticatedAccountId);
            if(openid==null || openid.isBlank()) throw ArticleSafetyChecks.unavailable();
            for(int offset=0;offset<content.length();) {
                int end=content.offsetByCodePoints(offset,Math.min(2000,content.codePointCount(offset,content.length())));
                var response=wx.msgSecCheck(WxMsgSecCheckRequest.builder().openid(openid).content(content.substring(offset,end)).version(2).scene(1).build());
                String result=response==null?null:response.getResultSuggest();
                if(response==null || !Integer.valueOf(0).equals(response.getErrcode())) throw ArticleSafetyChecks.unavailable();
                // Only the raw-response validator can confirm a keyword no-hit alongside a passing model.
                if(!response.isVerifiedEmptyKeywordPassStructure() && response.getDetail()!=null
                        && response.getDetail().stream().anyMatch(detail->detail==null
                        || !Integer.valueOf(0).equals(detail.getErrcode())
                        || ("pass".equals(result) && !"pass".equals(detail.getSuggest())))) throw ArticleSafetyChecks.unavailable();
                if("risky".equals(result) || "reject".equals(result)) throw rejected();
                if(!"pass".equals(result)) throw ArticleSafetyChecks.unavailable();
                offset=end;
            }
        } catch(ExternalServiceException | WebClientException | BusinessException failure) {
            var problem=ArticleSafetyChecks.unavailable(); problem.initCause(failure); throw problem;
        }
    }
    @Override @Transactional(propagation=Propagation.NEVER)
    public void media(long authenticatedAccountId,long articleId,List<MediaAttachmentBO> attachments) {
        for(var attachment:attachments) if("VIDEO".equals(attachment.getKind())) videoSafety.requirePassed(attachment,authenticatedAccountId);
        attachments=attachments.stream().filter(a->!"VIDEO".equals(a.getKind())).toList();
        if(attachments.isEmpty()) return;
        if(attachments.stream().anyMatch(image->!Boolean.TRUE.equals(image.getVerified()) || image.getObjectKey()==null)) throw ArticleSafetyChecks.unavailable();
        var reserved=reservations.reserveAuditLogs(AuditReserveBO.builder().auditScene(AuditScene.ARTICLE)
                .authenticatedActorAccountId(authenticatedAccountId).targetId(articleId)
                .mediaItems(attachments.stream().map(image->AuditReserveBO.MediaItem.builder()
                        .mediaType(MediaType.IMAGE).mediaUrl(image.getUrl()).build()).toList()).build());
        if(reserved==null || reserved.getMediaItems()==null || reserved.getMediaItems().size()!=attachments.size()) throw ArticleSafetyChecks.unavailable();
        var logIds=reserved.getMediaItems().stream().map(item->item.getAuditLogId()).toList();
        if(logIds.stream().anyMatch(java.util.Objects::isNull) || new java.util.HashSet<>(logIds).size()!=logIds.size()) throw ArticleSafetyChecks.unavailable();
        long started = System.nanoTime();
        do {
            var results = logs.selectPublicationAuditStates(logIds);
            if (results.size() != logIds.size()) throw ArticleSafetyChecks.unavailable();

            int awaitingPass = 0;
            int withoutWxTrace = 0;
            for (var result : results) {
                if (!Long.valueOf(articleId).equals(result.getTargetId())
                        || !Integer.valueOf(AuditScene.ARTICLE.getCode()).equals(result.getTargetType())) {
                    throw ArticleSafetyChecks.unavailable();
                }
                if (Integer.valueOf(AuditStatus.REJECT.getCode()).equals(result.getFinalResult())) {
                    throw rejected();
                }
                if (!Integer.valueOf(AuditStatus.PASS.getCode()).equals(result.getFinalResult())) {
                    awaitingPass++;
                    if (result.getWxTraceId() == null || result.getWxTraceId().isBlank()) withoutWxTrace++;
                }
            }
            if (awaitingPass == 0) return;

            long elapsed = System.nanoTime() - started;
            if (elapsed >= IMAGE_AUDIT_WAIT_NANOS) {
                log.atWarn()
                        .addKeyValue("errorCategory", "timeout")
                        .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(elapsed))
                        .log("Article image audit wait timed out: articleId={}, images={}, awaitingPass={}, withoutWxTrace={}",
                                articleId, logIds.size(), awaitingPass, withoutWxTrace);
                throw ArticleSafetyChecks.unavailable();
            }
            try {
                TimeUnit.NANOSECONDS.sleep(Math.min(IMAGE_AUDIT_POLL_NANOS, IMAGE_AUDIT_WAIT_NANOS - elapsed));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw ArticleSafetyChecks.unavailable();
            }
        } while (true);
    }
    private ContractProblemException rejected() { return ContractProblemException.conflict("content-rejected","Content was rejected by safety checks"); }
}
