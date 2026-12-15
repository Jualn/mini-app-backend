package cn.jualn.miniapp.module.audit.service.check;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.audit.api.AuditCheckResult;
import cn.jualn.miniapp.module.audit.api.CheckMediaCommand;
import cn.jualn.miniapp.module.audit.api.MediaAuditChecks;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import cn.jualn.miniapp.module.audit.service.media.MediaAuditTraces;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.WxMediaCheckAsyncRequest;
import cn.jualn.miniapp.third.wx.dto.WxMediaCheckAsyncResponse;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckRequest;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckResponse;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class WechatAuditChecks implements MediaAuditChecks {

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
    public AuditCheckResult doTextCheck(CheckTextCommand command) {
        assertAuditScene(command.getAuditScene());

        if (command.getAuditLogId() == null) {
            throw ContractProblemException.badRequest("auditLogId 不能为空");
        }
        if (command.getTargetId() == null) {
            throw ContractProblemException.badRequest("targetId 不能为空");
        }
        if (!StringUtils.hasText(command.getContent())) {
            throw ContractProblemException.badRequest("content 不能为空");
        }

        ContentAuditLog existing = contentAuditLogMapper.selectById(command.getAuditLogId());
        if (existing != null && !Objects.equals(existing.getFinalResult(), AuditStatus.PENDING.getCode())) {
            return AuditCheckResult.builder()
                    .passed(Objects.equals(existing.getFinalResult(), AuditStatus.PASS.getCode()))
                    .pending(false)
                    .traceId(existing.getWxTraceId())
                    .build();
        }

        WxMsgSecCheckRequest wxRequest = WxMsgSecCheckRequest.builder()
                .content(command.getContent())
                .version(2)
                .scene(command.getScene() == null ? DEFAULT_SCENE : command.getScene())
                .openid(command.getOpenid())
                .build();

        WxMsgSecCheckResponse wxResponse = wxClient.msgSecCheck(wxRequest);

        String suggest = wxResponse.getResultSuggest();
        Integer label = wxResponse.getResultLabel();
        AuditStatus finalResult = mapFinalResult(suggest);

        String reason = finalResult == AuditStatus.PASS ? null
                : String.format("微信审核拒绝：suggest=%s, label=%s", suggest,
                label == null ? "unknown" : label);
        if (!resultPersistenceService.completeText(command.getAuditLogId(), command.getAuditScene(), command.getTargetId(),
                wxResponse.getTraceId(), finalResult, textFacts(wxResponse,command.getAuditScene()), reason)) {
            log.warn("[AuditService.doTextCheck] 文本审核记录未更新，可能已处理或记录不存在，auditLogId={}, targetType={}, targetId={}",
                    command.getAuditLogId(), command.getAuditScene().getTargetType(), command.getTargetId());
        }

        return AuditCheckResult.builder()
                .passed(finalResult == AuditStatus.PASS)
                .pending(false)
                .traceId(wxResponse.getTraceId())
                .suggest(suggest)
                .label(label)
                .build();
    }

    /**
     * 多媒体审核提交。
     *
     * <p>先落库待审核记录，再写 Redis trace 绑定，保证 Redis 丢失时仍可通过数据库兜底恢复。</p>
     */
    @Override
    public AuditCheckResult doMediaCheck(CheckMediaCommand command) {
        assertAuditScene(command.getAuditScene());

        if (command.getAuditLogId() == null) {
            throw ContractProblemException.badRequest("auditLogId 不能为空");
        }
        if (command.getTargetId() == null) {
            throw ContractProblemException.badRequest("targetId 不能为空");
        }
        if (!StringUtils.hasText(command.getMediaUrl())) {
            throw ContractProblemException.badRequest("mediaUrl 不能为空");
        }

        ContentAuditLog existing = contentAuditLogMapper.selectById(command.getAuditLogId());
        if (existing != null && StringUtils.hasText(existing.getWxTraceId())) {
            return AuditCheckResult.builder().pending(true).traceId(existing.getWxTraceId()).build();
        }

        WxMediaCheckAsyncRequest wxRequest = WxMediaCheckAsyncRequest.builder()
                .mediaUrl(command.getMediaUrl())
                .mediaType(2)
                .version(2)
                .scene(command.getScene() == null ? DEFAULT_SCENE : command.getScene())
                .openid(command.getOpenid())
                .build();

        WxMediaCheckAsyncResponse wxResponse = wxClient.mediaCheckAsync(wxRequest);

        int rows = contentAuditLogMapper.update(
                ContentAuditLog.builder()
                        .wxTraceId(wxResponse.getTraceId())
                        .build(),
                new LambdaUpdateWrapper<ContentAuditLog>()
                        .eq(ContentAuditLog::getId, command.getAuditLogId())
                        .eq(ContentAuditLog::getTargetType, command.getAuditScene().getCode())
                        .eq(ContentAuditLog::getTargetId, command.getTargetId())
                        .eq(ContentAuditLog::getFinalResult, AuditStatus.PENDING.getCode())
        );

        if (rows <= 0) {
            log.warn("[AuditService.doMediaCheck] 媒体审核记录未绑定 traceId，可能已处理或记录不存在，auditLogId={}, auditScene={}, targetId={}, traceId={}",
                    command.getAuditLogId(), command.getAuditScene(), command.getTargetId(), wxResponse.getTraceId());
        }

        traces.bind(wxResponse.getTraceId(), command.getAuditLogId(), command.getAuditScene(), command.getTargetId());

        return AuditCheckResult.builder()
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
        if(!ContentSafetyReviewService.supported(scene)) return toJson(response);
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
