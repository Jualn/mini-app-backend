package cn.jualn.miniapp.module.audit.service;

import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.module.audit.enums.AuditScene;
import cn.jualn.miniapp.common.exception.BusinessException;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.ExternalServiceException;
import cn.jualn.miniapp.common.result.ResultCode;
import cn.jualn.miniapp.module.audit.bo.AuditReserveResultBO;
import cn.jualn.miniapp.module.article.service.ArticleSafetyChecks;
import cn.jualn.miniapp.module.article.service.ArticleSafetyChecks.Reason;
import cn.jualn.miniapp.module.audit.bo.AuditReserveBO;
import cn.jualn.miniapp.module.audit.enums.AuditStatus;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckRequest;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckResponse;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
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

    @Value("${app.article.wechat-image-audit-enabled:false}")
    private boolean wechatImageAuditEnabled;

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public void text(long authenticatedAccountId, String content) {
        if (content == null || content.isBlank()) return;

        String openid;
        try {
            openid = users.getMiniOpenid(authenticatedAccountId);
        } catch (BusinessException failure) {
            if (failure.getResultCode() == ResultCode.USER_NOT_FOUND) {
                throw missingTextIdentity(failure);
            }
            throw unavailable(Reason.TEXT_IDENTITY_UNAVAILABLE, "The Mini Program identity could not be verified. Try again later.", failure);
        } catch (DataAccessException failure) {
            throw unavailable(Reason.TEXT_IDENTITY_UNAVAILABLE, "The Mini Program identity could not be verified. Try again later.", failure);
        }
        if (openid == null || openid.isBlank()) throw missingTextIdentity(null);

        for (int offset = 0; offset < content.length(); ) {
            int end = content.offsetByCodePoints(offset, Math.min(2000, content.codePointCount(offset, content.length())));
            WxMsgSecCheckResponse response;
            try {
                response = wx.msgSecCheck(WxMsgSecCheckRequest.builder().openid(openid)
                        .content(content.substring(offset, end)).version(2).scene(1).build());
            } catch (ExternalServiceException | WebClientException | BusinessException failure) {
                throw unavailable(Reason.TEXT_PROVIDER_UNAVAILABLE, "The WeChat text safety request failed. Try again later or contact support if the problem persists.", failure);
            }
            if (response == null || !Integer.valueOf(0).equals(response.getErrcode())) {
                throw unavailable(Reason.TEXT_PROVIDER_UNAVAILABLE, "The WeChat text safety service did not return a usable response. Try again later.", null);
            }
            String result = response.getResultSuggest();
            // Only the raw-response validator can confirm a keyword no-hit alongside a passing model.
            if (!response.isVerifiedEmptyKeywordPassStructure() && response.getDetail() != null
                    && response.getDetail().stream().anyMatch(detail -> detail == null
                    || !Integer.valueOf(0).equals(detail.getErrcode())
                    || ("pass".equals(result) && !"pass".equals(detail.getSuggest())))) {
                throw unavailable(Reason.TEXT_RESULT_UNAVAILABLE, "The WeChat text safety decision and its details are inconsistent. Contact support.", null);
            }
            if ("risky".equals(result) || "reject".equals(result)) {
                throw ContractProblemException.conflict("content-rejected", "The text did not pass the safety check. Check the title, body, links and attachment text.");
            }
            if ("review".equals(result)) {
                throw unavailable(Reason.TEXT_REVIEW_REQUIRED, "The WeChat text safety decision requires review. Check the submitted text before trying again.", null);
            }
            if (!"pass".equals(result)) {
                throw unavailable(Reason.TEXT_RESULT_UNAVAILABLE, "WeChat did not return a conclusive text safety decision. Try again later.", null);
            }
            offset = end;
        }
    }

    @Override @Transactional(propagation=Propagation.NEVER)
    public void media(long authenticatedAccountId,long articleId,List<MediaAttachmentBO> attachments) {
        for(var attachment:attachments) if("VIDEO".equals(attachment.getKind())) videoSafety.requirePassed(attachment,authenticatedAccountId);
        attachments=attachments.stream().filter(a->!"VIDEO".equals(a.getKind())).toList();
        if(attachments.isEmpty()) return;
        if (attachments.stream().anyMatch(image -> !Boolean.TRUE.equals(image.getVerified())
                || image.getObjectKey() == null)) {
            throw unavailable(Reason.IMAGE_NOT_VERIFIED, "One or more images have not passed attachment verification. Check their upload status.", null);
        }

        AuditReserveResultBO reserved;
        try {
            reserved = reservations.reserveAuditLogs(AuditReserveBO.builder().auditScene(AuditScene.ARTICLE)
                    .authenticatedActorAccountId(authenticatedAccountId).targetId(articleId)
                    .mediaItems(attachments.stream().map(image -> AuditReserveBO.MediaItem.builder()
                            .mediaType(MediaType.IMAGE).mediaUrl(image.getUrl()).build()).toList()).build());
        } catch (DataAccessException failure) {
            throw unavailable(Reason.IMAGE_SUBMISSION_UNAVAILABLE, "The image safety checks could not be registered. Try again later or contact support if the problem persists.", failure);
        }
        if (reserved == null || reserved.getMediaItems() == null
                || reserved.getMediaItems().size() != attachments.size()) {
            throw unavailable(Reason.IMAGE_SUBMISSION_UNAVAILABLE, "The image safety checks could not be registered. Try again later or contact support if the problem persists.", null);
        }
        var logIds = reserved.getMediaItems().stream()
                .map(item -> item == null ? null : item.getAuditLogId()).toList();
        if (logIds.stream().anyMatch(Objects::isNull) || new HashSet<>(logIds).size() != logIds.size()) {
            throw unavailable(Reason.IMAGE_STATUS_UNAVAILABLE, "The image safety records are missing or do not match this publication request. Contact support with the request reference.", null);
        }

        long started = System.nanoTime();
        do {
            List<ContentAuditLog> results;
            try {
                results = logs.selectPublicationAuditStates(logIds);
            } catch (DataAccessException failure) {
                throw unavailable(Reason.IMAGE_STATUS_UNAVAILABLE, "The image safety progress could not be retrieved. Try again later.", failure);
            }
            if (results.size() != logIds.size()) {
                throw unavailable(Reason.IMAGE_STATUS_UNAVAILABLE, "The image safety records are missing or do not match this publication request. Contact support with the request reference.", null);
            }

            int awaitingPass = 0;
            int withoutWxTrace = 0;
            for (var result : results) {
                if (!Long.valueOf(articleId).equals(result.getTargetId())
                        || !Integer.valueOf(AuditScene.ARTICLE.getCode()).equals(result.getTargetType())) {
                    throw unavailable(Reason.IMAGE_STATUS_UNAVAILABLE, "The image safety records are missing or do not match this publication request. Contact support with the request reference.", null);
                }
                if (Integer.valueOf(AuditStatus.REJECT.getCode()).equals(result.getFinalResult())) {
                    throw ContractProblemException.conflict("content-rejected", "One or more images did not pass the safety check. Check the cover and article images.");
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
                throw imageTimeoutProblem(awaitingPass, withoutWxTrace);
            }
            try {
                TimeUnit.NANOSECONDS.sleep(Math.min(IMAGE_AUDIT_POLL_NANOS, IMAGE_AUDIT_WAIT_NANOS - elapsed));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw unavailable(Reason.IMAGE_WAIT_INTERRUPTED, "Waiting for the image safety results was interrupted. Read the current article state before retrying.", e);
            }
        } while (true);
    }
    static ContractProblemException imageTimeoutProblem(int awaitingPass, int withoutWxTrace) {
        if (withoutWxTrace == awaitingPass) {
            return ArticleSafetyChecks.unavailable(Reason.IMAGE_ACCEPTANCE_PENDING,
                    "The image safety check timed out. Images without a recorded WeChat acknowledgement: %d.".formatted(awaitingPass));
        }
        if (withoutWxTrace == 0) {
            return ArticleSafetyChecks.unavailable(Reason.IMAGE_RESULT_PENDING,
                    "The image safety check timed out. Images acknowledged by WeChat and still awaiting a passing decision: %d.".formatted(awaitingPass));
        }
        return ArticleSafetyChecks.unavailable(Reason.IMAGE_ACCEPTANCE_PENDING,
                "The image safety check timed out. Images still awaiting a passing decision: %d. Of these, images without a recorded WeChat acknowledgement: %d.".formatted(awaitingPass, withoutWxTrace));
    }

    private ContractProblemException missingTextIdentity(Throwable cause) {
        return unavailable(Reason.TEXT_IDENTITY_REQUIRED, "A linked WeChat Mini Program identity is required for text safety checks. Check the account binding and try again.", cause);
    }

    private ContractProblemException unavailable(Reason reason, String detail, Throwable cause) {
        String code = cause instanceof ExternalServiceException external ? external.getProviderCode() : null;
        log.warn("Article content safety check unavailable: reason={}, exceptionType={}, providerCode={}",
                reason.wireValue(), cause == null ? null : cause.getClass().getSimpleName(),
                code != null && code.matches("-?[0-9]{1,10}") ? code : null);
        var problem = ArticleSafetyChecks.unavailable(reason, detail);
        if (cause != null) problem.initCause(cause);
        return problem;
    }
}
