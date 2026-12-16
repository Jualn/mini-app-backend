package cn.jualn.miniapp.module.publicevent.service.management;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyInvalidation;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventDetails;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 公共事项发布、下架和生命周期迁移；包内编辑协作参与原事务。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PublicEventLifecycleService {
    private final CurrentAuthorization authorization;
    private final PublicEventMapper examInfoMapper;
    private final RedisService redisService;
    private final PublicEventNotifications notifications;
    private final PublicEventDetails details;
    @Autowired
    private AdminAuditJournal managementAudit;
    @Autowired
    private ObjectProvider<ContentSafetyInvalidation> safetyReviews;

    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PublicEventDetail transitionAdminPublicEvent(Long id, Long operatorId, String ifMatch, String action) {
        String permission = switch (action) {
            case "publish" -> "public-event:publish";
            case "unpublish" -> "public-event:unpublish";
            case "cancel", "end" -> "public-event:lifecycle";
            default -> throw ContractProblemException.forbidden("无权限访问");
        };
        authorization.require(operatorId, "PUBLIC_EVENT",permission);

        requireOperator(operatorId);
        PublicEvent current = lockedEvent(id);
        long version = current.getContractVersion() == null ? 1L : current.getContractVersion();
        StrongEtag.require(ifMatch, "public-event", id, version);
        int publication = current.getPublishStatus() == null ? 0 : current.getPublishStatus();
        int lifecycle = current.getLifecycleStatus() == null ? 0 : current.getLifecycleStatus();
        int nextPublication = publication; int nextLifecycle = lifecycle;
        boolean publishing = false;
        switch (action) {
            case "publish" -> {
                if (publication == 1) return details.load(current);
                validatePublish(current);
                nextPublication = 1;
                publishing = true;
            }
            case "unpublish" -> {
                if (publication == 2) return details.load(current);
                if (publication != 1)
                    throw ContractProblemException.conflict(
                            "state-conflict", "Only published content can be unpublished");
                nextPublication = 2;
            }
            case "cancel" -> {
                if (lifecycle == 2) return details.load(current);
                if (publication != 1 || lifecycle != 0)
                    throw ContractProblemException.conflict(
                            "state-conflict", "Only a published active public event can be cancelled");
                nextPublication = 1;
                nextLifecycle = 2;
            }
            case "end" -> {
                if (lifecycle == 1) return details.load(current);
                if (publication != 1 || lifecycle != 0)
                    throw ContractProblemException.conflict(
                            "state-conflict", "Only a published active public event can be ended");
                nextLifecycle = 1;
            }
            default -> throw ContractProblemException.badRequest("Unknown lifecycle action");
        }
        if(examInfoMapper.transitionContract(id,version,nextPublication,nextLifecycle,publishing)!=1)
            throw ContractProblemException.preconditionFailed();
        notifications.clearReminder(id, current.getTitle());
        if("unpublish".equals(action)) safetyReviews.getObject().invalidateSubject(3,id);
        PublicEvent changed=examInfoMapper.selectForUpdate(id);
        if (publishing && nextLifecycle == 0) notifications.refreshEventReminder(changed);
        if ("cancel".equals(action)) {
            notifications.cancelled(id, changed);
        }
        invalidateEventAfterCommit(id);
        managementAudit.operation(UUID.randomUUID().toString(), operatorId, switch (action) {
            case "publish" -> "publishPublicEvent";
            case "unpublish" -> "unpublishPublicEvent";
            case "cancel" -> "cancelPublicEvent";
            default -> "endPublicEvent";
        }, "PUBLIC_EVENT", String.valueOf(id), LocalDateTime.now(ZoneOffset.UTC));
        return details.load(changed);
    }

    void validatePublish(PublicEvent exam) {
        List<ContractProblemException.Violation> errors = new ArrayList<>();
        if (exam.getTitle() == null || exam.getTitle().isBlank()) errors.add(publishError("/title", "标题不能为空"));
        if (exam.getSummary() == null || exam.getSummary().isBlank()) errors.add(publishError("/summary", "摘要不能为空"));
        if (exam.getEventType() == null) errors.add(publishError("/type", "类型不能为空"));
        if (exam.getSourceName() == null || exam.getSourceName().isBlank()) errors.add(publishError("/sourceName", "来源名称不能为空"));
        if ((exam.getSourceUrl() == null || exam.getSourceUrl().isBlank())
                && (exam.getOfficialUrl() == null || exam.getOfficialUrl().isBlank()))
            errors.add(publishError("/sourceUrl", "sourceUrl或officialUrl至少提供一个"));
        if (!errors.isEmpty()) throw ContractProblemException.conflict(
                "publish-validation-failed", "PublicEvent未满足发布完整性", errors);
    }

    void invalidateEventAfterCommit(Long id) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override public void afterCommit() {
                        try {
                            redisService.delete(RedisKeyConstant.examDetail(id));
                            redisService.delete(RedisKeyConstant.targetExists(TargetType.EXAM.getKey(), id));
                        } catch (RuntimeException e) { log.error("公共事项缓存失效失败，id={}", id, e); }
                    }
                });
    }

    PublicEvent lockedEvent(Long id) {
        if (id == null) throw ContractProblemException.badRequest("请求参数错误");
        PublicEvent exam = examInfoMapper.selectForUpdate(id);
        if (exam == null) throw ContractProblemException.notFound("考试信息不存在");
        return exam;
    }

    private void requireOperator(Long id) {
        if (id == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
    }

    private ContractProblemException.Violation publishError(
            String pointer, String detail) {
        return new ContractProblemException.Violation(
                "body", pointer, "REQUIRED", detail);
    }

}
