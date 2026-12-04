package cn.jualn.miniapp.module.audit.service;

import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.module.audit.enums.AuditScene;
import cn.jualn.miniapp.common.exception.BusinessException;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.ExternalServiceException;
import cn.jualn.miniapp.common.result.ResultCode;
import cn.jualn.miniapp.module.audit.bo.AuditReserveResultBO;
import cn.jualn.miniapp.module.article.service.ArticleSafetyChecks;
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
            throw unavailable("text identity lookup failed", "暂时无法核验当前账号的小程序身份，请稍后重试。", failure);
        } catch (DataAccessException failure) {
            throw unavailable("text identity lookup failed", "暂时无法核验当前账号的小程序身份，请稍后重试。", failure);
        }
        if (openid == null || openid.isBlank()) throw missingTextIdentity(null);

        for (int offset = 0; offset < content.length(); ) {
            int end = content.offsetByCodePoints(offset, Math.min(2000, content.codePointCount(offset, content.length())));
            WxMsgSecCheckResponse response;
            try {
                response = wx.msgSecCheck(WxMsgSecCheckRequest.builder().openid(openid)
                        .content(content.substring(offset, end)).version(2).scene(1).build());
            } catch (ExternalServiceException | WebClientException | BusinessException failure) {
                throw unavailable("text provider request failed", "微信文字审核请求失败，请稍后重试；持续失败时请联系管理员。", failure);
            }
            if (response == null || !Integer.valueOf(0).equals(response.getErrcode())) {
                throw unavailable("text provider response unavailable", "微信文字审核没有返回可用结果，请稍后重试。", null);
            }
            String result = response.getResultSuggest();
            // Only the raw-response validator can confirm a keyword no-hit alongside a passing model.
            if (!response.isVerifiedEmptyKeywordPassStructure() && response.getDetail() != null
                    && response.getDetail().stream().anyMatch(detail -> detail == null
                    || !Integer.valueOf(0).equals(detail.getErrcode())
                    || ("pass".equals(result) && !"pass".equals(detail.getSuggest())))) {
                throw unavailable("text decision contradicts detail", "微信文字审核返回的结论与明细不一致，请联系管理员处理。", null);
            }
            if ("risky".equals(result) || "reject".equals(result)) {
                throw ContractProblemException.conflict("content-rejected", "文字内容未通过安全审核，请检查标题、正文、链接和附件文字。");
            }
            if ("review".equals(result)) {
                throw unavailable("text decision requires review", "微信文字审核返回需复核，暂时无法确认通过。请检查待审核文字后再提交。", null);
            }
            if (!"pass".equals(result)) {
                throw unavailable("text decision unknown", "微信文字审核未返回明确结论，请稍后重试。", null);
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
            throw unavailable("image verification missing", "有图片尚未完成附件核验，请检查附件状态或重新上传对应图片。", null);
        }

        AuditReserveResultBO reserved;
        try {
            reserved = reservations.reserveAuditLogs(AuditReserveBO.builder().auditScene(AuditScene.ARTICLE)
                    .authenticatedActorAccountId(authenticatedAccountId).targetId(articleId)
                    .mediaItems(attachments.stream().map(image -> AuditReserveBO.MediaItem.builder()
                            .mediaType(MediaType.IMAGE).mediaUrl(image.getUrl()).build()).toList()).build());
        } catch (DataAccessException failure) {
            throw unavailable("image reservation failed", "图片审核任务创建失败，请稍后重试；持续失败时请联系管理员。", failure);
        }
        if (reserved == null || reserved.getMediaItems() == null
                || reserved.getMediaItems().size() != attachments.size()) {
            throw unavailable("image reservation incomplete", "图片审核任务创建失败，请稍后重试；持续失败时请联系管理员。", null);
        }
        var logIds = reserved.getMediaItems().stream()
                .map(item -> item == null ? null : item.getAuditLogId()).toList();
        if (logIds.stream().anyMatch(Objects::isNull) || new HashSet<>(logIds).size() != logIds.size()) {
            throw unavailable("image reservation identifiers invalid", "图片审核记录缺失或与本次发布不匹配，请联系管理员按请求编号排查。", null);
        }

        long started = System.nanoTime();
        do {
            List<ContentAuditLog> results;
            try {
                results = logs.selectPublicationAuditStates(logIds);
            } catch (DataAccessException failure) {
                throw unavailable("image result lookup failed", "暂时无法读取图片审核进度，请稍后重试。", failure);
            }
            if (results.size() != logIds.size()) {
                throw unavailable("image audit results missing", "图片审核记录缺失或与本次发布不匹配，请联系管理员按请求编号排查。", null);
            }

            int awaitingPass = 0;
            int withoutWxTrace = 0;
            for (var result : results) {
                if (!Long.valueOf(articleId).equals(result.getTargetId())
                        || !Integer.valueOf(AuditScene.ARTICLE.getCode()).equals(result.getTargetType())) {
                    throw unavailable("image audit result mismatch", "图片审核记录缺失或与本次发布不匹配，请联系管理员按请求编号排查。", null);
                }
                if (Integer.valueOf(AuditStatus.REJECT.getCode()).equals(result.getFinalResult())) {
                    throw ContractProblemException.conflict("content-rejected", "有图片未通过安全审核，请检查封面和正文中的图片。");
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
                throw ArticleSafetyChecks.unavailable(imageTimeoutDetail(awaitingPass, withoutWxTrace));
            }
            try {
                TimeUnit.NANOSECONDS.sleep(Math.min(IMAGE_AUDIT_POLL_NANOS, IMAGE_AUDIT_WAIT_NANOS - elapsed));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw unavailable("image wait interrupted", "图片审核等待被中断，请重新读取文章状态后再提交。", e);
            }
        } while (true);
    }
    static String imageTimeoutDetail(int awaitingPass, int withoutWxTrace) {
        if (withoutWxTrace == awaitingPass) {
            return "图片审核等待超时：还有 %d 张图片尚无微信受理记录，请稍后重试。".formatted(awaitingPass);
        }
        if (withoutWxTrace == 0) {
            return "图片审核等待超时：微信已受理，仍有 %d 张图片未返回通过结果，请稍后再提交。".formatted(awaitingPass);
        }
        return "图片审核等待超时：还有 %d 张图片待通过，其中 %d 张尚无微信受理记录。请稍后再提交。".formatted(awaitingPass, withoutWxTrace);
    }

    private ContractProblemException missingTextIdentity(Throwable cause) {
        return unavailable("text identity unavailable", "当前账号缺少小程序身份，无法发起微信文字审核。请确认已绑定并登录过小程序。", cause);
    }

    private ContractProblemException unavailable(String reason, String detail, Throwable cause) {
        String code = cause instanceof ExternalServiceException external ? external.getProviderCode() : null;
        log.warn("Article content safety check unavailable: reason={}, exceptionType={}, providerCode={}",
                reason, cause == null ? null : cause.getClass().getSimpleName(),
                code != null && code.matches("-?[0-9]{1,10}") ? code : null);
        var problem = ArticleSafetyChecks.unavailable(detail);
        if (cause != null) problem.initCause(cause);
        return problem;
    }
}
