package cn.jualn.miniapp.module.audit.service.impl;

import cn.jualn.miniapp.module.audit.enums.AuditScene;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.audit.service.media.MediaAuditTraces;
import cn.jualn.miniapp.module.audit.bo.*;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.enums.AuditStatus;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.service.AuditService;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.WxMediaCheckAsyncRequest;
import cn.jualn.miniapp.third.wx.dto.WxMediaCheckAsyncResponse;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckRequest;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckResponse;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditServiceImpl implements AuditService {

    private static final Integer DEFAULT_SCENE = 3;
    private static final String SUGGEST_PASS = "pass";

    private static final Set<AuditScene> AUDIT_ALLOWED_SCENES =
            Set.of(
                    AuditScene.POST,
                    AuditScene.COMMENT,
                    AuditScene.ACTIVITY,
                    AuditScene.EXAM,
                    AuditScene.USER_NICKNAME,
                    AuditScene.USER_AVATAR,
                    AuditScene.USER_BIO,
                    AuditScene.USER_BACKGROUND,
                    AuditScene.ARTICLE,
                    AuditScene.POST_EDIT,
                    AuditScene.OFFICIAL_CONTENT_CANDIDATE,
                    AuditScene.POINTS_MATERIAL,
                    AuditScene.LEARNING_TASK_MATERIAL
            );

    private final WxClient wxClient;
    private final ContentAuditLogMapper contentAuditLogMapper;
    private final MediaAuditTraces traces;
    private final ObjectMapper objectMapper;
    private final AuditResultPersistenceService resultPersistenceService;

    /**
     * 文本审核是“外部微信调用 + 本地落库”的组合流程。
     * <p>这里不加外层事务，避免将远程调用纳入本地事务后带来不必要的锁持有和回滚复杂度。</p>
     */
    @Override
    public AuditCheckResultBO doTextCheck(AuditTextCheckBO bo) {
        assertAuditScene(bo.getAuditScene());

        if (bo.getAuditLogId() == null) {
            throw ContractProblemException.badRequest("auditLogId 不能为空");
        }
        if (bo.getTargetId() == null) {
            throw ContractProblemException.badRequest("targetId 不能为空");
        }
        if (!StringUtils.hasText(bo.getContent())) {
            throw ContractProblemException.badRequest("content 不能为空");
        }

        ContentAuditLog existing = contentAuditLogMapper.selectById(bo.getAuditLogId());
        if (existing != null && !Objects.equals(existing.getFinalResult(), AuditStatus.PENDING.getCode())) {
            return AuditCheckResultBO.builder()
                    .passed(Objects.equals(existing.getFinalResult(), AuditStatus.PASS.getCode()))
                    .pending(false)
                    .traceId(existing.getWxTraceId())
                    .build();
        }

        WxMsgSecCheckRequest wxRequest = WxMsgSecCheckRequest.builder()
                .content(bo.getContent())
                .version(2)
                .scene(bo.getScene() == null ? DEFAULT_SCENE : bo.getScene())
                .openid(bo.getOpenid())
                .build();

        WxMsgSecCheckResponse wxResponse = wxClient.msgSecCheck(wxRequest);

        String suggest = wxResponse.getResultSuggest();
        Integer label = wxResponse.getResultLabel();
        AuditStatus finalResult = mapFinalResult(suggest);

        String reason = finalResult == AuditStatus.PASS ? null
                : String.format("微信审核拒绝：suggest=%s, label=%s", suggest,
                label == null ? "unknown" : label);
        if (!resultPersistenceService.completeText(bo.getAuditLogId(), bo.getAuditScene(), bo.getTargetId(),
                wxResponse.getTraceId(), finalResult, textFacts(wxResponse,bo.getAuditScene()), reason)) {
            log.warn("[AuditService.doTextCheck] 文本审核记录未更新，可能已处理或记录不存在，auditLogId={}, targetType={}, targetId={}",
                    bo.getAuditLogId(), bo.getAuditScene().getTargetType(), bo.getTargetId());
        }

        return AuditCheckResultBO.builder()
                .passed(finalResult == AuditStatus.PASS)
                .pending(false)
                .traceId(wxResponse.getTraceId())
                .suggest(suggest)
                .label(label)
                .build();
    }

    /**
     * 文本审核完成后，同事务写入审核事实与 Outbox；业务回调由 Stream Handler 执行。
     */
    @Override
    public void processTextAudit(AuditTextCheckBO bo) {
        doTextCheck(bo);
    }

    /**
     * 多媒体审核提交。
     *
     * <p>先落库待审核记录，再写 Redis trace 绑定，保证 Redis 丢失时仍可通过数据库兜底恢复。</p>
     */
    @Override
    public AuditCheckResultBO doMediaCheck(AuditMediaCheckBO bo) {
        assertAuditScene(bo.getAuditScene());

        if (bo.getAuditLogId() == null) {
            throw ContractProblemException.badRequest("auditLogId 不能为空");
        }
        if (bo.getTargetId() == null) {
            throw ContractProblemException.badRequest("targetId 不能为空");
        }
        if (!StringUtils.hasText(bo.getMediaUrl())) {
            throw ContractProblemException.badRequest("mediaUrl 不能为空");
        }

        ContentAuditLog existing = contentAuditLogMapper.selectById(bo.getAuditLogId());
        if (existing != null && StringUtils.hasText(existing.getWxTraceId())) {
            return AuditCheckResultBO.builder().pending(true).traceId(existing.getWxTraceId()).build();
        }

        WxMediaCheckAsyncRequest wxRequest = WxMediaCheckAsyncRequest.builder()
                .mediaUrl(bo.getMediaUrl())
                .mediaType(2)
                .version(2)
                .scene(bo.getScene() == null ? DEFAULT_SCENE : bo.getScene())
                .openid(bo.getOpenid())
                .build();

        WxMediaCheckAsyncResponse wxResponse = wxClient.mediaCheckAsync(wxRequest);

        int rows = contentAuditLogMapper.update(
                ContentAuditLog.builder()
                        .wxTraceId(wxResponse.getTraceId())
                        .build(),
                new LambdaUpdateWrapper<ContentAuditLog>()
                        .eq(ContentAuditLog::getId, bo.getAuditLogId())
                        .eq(ContentAuditLog::getTargetType, bo.getAuditScene().getCode())
                        .eq(ContentAuditLog::getTargetId, bo.getTargetId())
                        .eq(ContentAuditLog::getFinalResult, AuditStatus.PENDING.getCode())
        );

        if (rows <= 0) {
            log.warn("[AuditService.doMediaCheck] 媒体审核记录未绑定 traceId，可能已处理或记录不存在，auditLogId={}, auditScene={}, targetId={}, traceId={}",
                    bo.getAuditLogId(), bo.getAuditScene(), bo.getTargetId(), wxResponse.getTraceId());
        }

        traces.bind(wxResponse.getTraceId(), bo.getAuditLogId(), bo.getAuditScene(), bo.getTargetId());

        return AuditCheckResultBO.builder()
                .passed(null)
                .pending(true)
                .traceId(wxResponse.getTraceId())
                .suggest(null)
                .label(null)
                .build();
    }

    /**
     * 校验目标类型。
     *
     * @param auditScene 目标类型
     * @throws ContractProblemException 当 targetType 不支持时抛出
     */
    private void assertAuditScene(AuditScene auditScene) {
        if (!AUDIT_ALLOWED_SCENES.contains(auditScene)) {
            throw ContractProblemException.badRequest("不支持的审核场景");
        }
    }

    private String textFacts(cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckResponse response,AuditScene scene) {
        if(!cn.jualn.miniapp.module.audit.service.ContentSafetyReviewService.supported(scene)) return toJson(response);
        com.fasterxml.jackson.databind.node.ObjectNode raw=objectMapper.valueToTree(response);
        raw.put("_verifiedPass", response.isVerifiedPassStructure()
                || response.isVerifiedEmptyKeywordPassStructure());
        return raw.toString();
    }

    private AuditStatus mapFinalResult(String suggest) {
        if (SUGGEST_PASS.equalsIgnoreCase(suggest)) {
            return AuditStatus.PASS;
        }
        return AuditStatus.REJECT;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            log.warn("[AuditService.toJson] JSON 序列化失败", e);
            return "{}";
        }
    }
}
