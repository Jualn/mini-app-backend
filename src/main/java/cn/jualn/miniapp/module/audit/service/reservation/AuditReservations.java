package cn.jualn.miniapp.module.audit.service.reservation;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.observability.ObservabilityContext;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.async.job.JobDefinition;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.audit.api.ReserveAuditCommand;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditSource;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.check.AuditMediaJobPayload;
import cn.jualn.miniapp.module.audit.service.check.AuditTextJobPayload;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import cn.jualn.miniapp.module.audit.service.safety.SafetyReviewIntake;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class AuditReservations implements AuditReservationService {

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
                    AuditScene.OFFICIAL_CONTENT_CANDIDATE
            );

    private final ContentAuditLogMapper contentAuditLogMapper;
    private final JobService jobService;
    private final SafetyReviewIntake reviews;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuditReservationResult reserveAuditLogs(ReserveAuditCommand command) {
        if (command == null) {
            throw ContractProblemException.badRequest("审核预占参数不能为空");
        }

        assertAuditScene(command.getAuditScene());
        boolean requiresTrustedActor = command.getAuditScene() == AuditScene.ARTICLE
                || command.getAuditScene() == AuditScene.OFFICIAL_CONTENT_CANDIDATE;
        Long actor = requiresTrustedActor ? command.getAuthenticatedActorAccountId() : UserContext.getUserId();
        if (requiresTrustedActor && (actor == null || actor <= 0)) {
            throw ContractProblemException.badRequest("Article audit requires trusted actor context");
        }

        if (command.getTargetId() == null) {
            throw ContractProblemException.badRequest("targetId 不能为空");
        }

        if (command.isManualOnly()) {
            if (!ContentSafetyReviewService.supported(command.getAuditScene()))
                throw ContractProblemException.badRequest("不支持的审核场景");
            var intake = ContentAuditLog.builder().targetType(command.getAuditScene().getCode()).targetId(command.getTargetId())
                    .auditSource(AuditSource.WEB_MANUAL_INTAKE.getCode()).finalResult(AuditStatus.PENDING.getCode()).build();
            contentAuditLogMapper.insert(intake);
            var result = AuditReservationResult.builder().manualTaskId(intake.getId()).build();
            reviews.reserve(command, result);
            return result;
        }

        Long textAuditLogId = null;
        List<Long> textAuditLogIds = new ArrayList<>();
        List<AuditReservationResult.MediaItem> mediaResults = new ArrayList<>();

        if (StringUtils.hasText(command.getTextContent())) {
            for(String text: textChunks(command)) {
                ContentAuditLog textLog = ContentAuditLog.builder()
                        .targetType(command.getAuditScene().getCode())
                        .targetId(command.getTargetId())
                        .auditSource(AuditSource.WX_AUTO.getCode())
                        .finalResult(AuditStatus.PENDING.getCode())
                        .build();

                contentAuditLogMapper.insert(textLog);
                textAuditLogIds.add(textLog.getId());
                if(textAuditLogId==null) textAuditLogId = textLog.getId();
                jobService.create(new JobDefinition("audit.text.submit", 1, ObservabilityContext.ensureOperationId(),
                        "audit-log:" + textLog.getId(), "content-audit-log", String.valueOf(textLog.getId()),
                        new AuditTextJobPayload(textLog.getId(), command.getAuditScene(), command.getTargetId(),
                                text, wxScene(command.getAuditScene()), actor),
                        LocalDateTime.now(TimeConfig.BUSINESS_ZONE), 4));
            }
        }

        if (!CollectionUtils.isEmpty(command.getMediaItems())) {
            for (ReserveAuditCommand.MediaItem item : command.getMediaItems()) {
                if (item == null || !StringUtils.hasText(item.getMediaUrl())) {
                    continue;
                }

                ContentAuditLog mediaLog = ContentAuditLog.builder()
                        .targetType(command.getAuditScene().getCode())
                        .targetId(command.getTargetId())
                        .auditSource(AuditSource.WX_AUTO.getCode())
                        .finalResult(AuditStatus.PENDING.getCode())
                        .build();

                contentAuditLogMapper.insert(mediaLog);

                jobService.create(new JobDefinition("audit.media.submit", 1, ObservabilityContext.ensureOperationId(),
                        "audit-log:" + mediaLog.getId(), "content-audit-log", String.valueOf(mediaLog.getId()),
                        new AuditMediaJobPayload(mediaLog.getId(), command.getAuditScene(), command.getTargetId(),
                                item.getMediaUrl(), item.getMediaType(), wxScene(command.getAuditScene()), actor),
                        LocalDateTime.now(TimeConfig.BUSINESS_ZONE), 4));

                mediaResults.add(AuditReservationResult.MediaItem.builder()
                        .auditLogId(mediaLog.getId())
                        .mediaType(item.getMediaType())
                        .mediaUrl(item.getMediaUrl())
                        .build());
            }
        }

        var result = AuditReservationResult.builder()
                .textAuditLogId(textAuditLogId).textAuditLogIds(textAuditLogIds)
                .mediaItems(mediaResults)
                .build();
        reviews.reserve(command, result);
        return result;
    }

    private List<String> textChunks(ReserveAuditCommand input) {
        if(!ContentSafetyReviewService.supported(input.getAuditScene())) return List.of(input.getTextContent());
        var chunks=new ArrayList<String>();String text=input.getTextContent();
        for(int start=0;start<text.length();) {
            int end=text.offsetByCodePoints(start,Math.min(2000,text.codePointCount(start,text.length())));
            chunks.add(text.substring(start,end));start=end;
        }
        return chunks;
    }

    private int wxScene(AuditScene scene) {
        return switch (scene) {
            case USER_NICKNAME, USER_AVATAR, USER_BIO, USER_BACKGROUND -> 1;
            case COMMENT -> 2;
            default -> 3;
        };
    }

    private void assertAuditScene(AuditScene auditScene) {
        if (!AUDIT_ALLOWED_SCENES.contains(auditScene)) {
            throw ContractProblemException.badRequest("不支持的审核场景");
        }
    }
}
