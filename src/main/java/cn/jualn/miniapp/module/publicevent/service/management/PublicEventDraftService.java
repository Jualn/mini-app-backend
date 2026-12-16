package cn.jualn.miniapp.module.publicevent.service.management;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.eventcontent.service.EventContentService;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.service.projection.PublicEventProjection;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventDetails;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.service.ReplaceTimelineCommand;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 公共事项管理草稿和条件替换保存。 */
@Service
@RequiredArgsConstructor
public class PublicEventDraftService {
    private final CurrentAuthorization authorization;
    private final EventContentService eventContentService;
    private final PublicEventMapper examInfoMapper;
    private final PublicEventProjection examConverter;
    private final MediaService mediaService;
    private final TimelineService timelineService;
    private final PublicEventLifecycleService lifecycle;
    private final PublicEventDetails details;
    private final PublicEventNotifications notifications;
    @Autowired
    private AdminAuditJournal managementAudit;

    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PublicEventDetail createAdminPublicEvent(SavePublicEventDraftCommand command) {
        authorization.require(command.getOperatorId(), "PUBLIC_EVENT","public-event:edit");

        validateOperationsSave(command);
        PublicEvent exam = examConverter.toOperationsEntity(command);
        exam.setUserId(command.getOperatorId());
        exam.setPublishStatus(0);
        exam.setLifecycleStatus(0);
        if (examInfoMapper.insert(exam) != 1) throw operationDenied("公共事项创建失败");
        saveOperationsChildren(exam, command);
        managementAudit.operation(UUID.randomUUID().toString(),command.getOperatorId(),"createPublicEvent","PUBLIC_EVENT",String.valueOf(exam.getId()),LocalDateTime.now(ZoneOffset.UTC));
        return details.load(examInfoMapper.selectForUpdate(exam.getId()));
    }

    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PublicEventDetail replaceAdminPublicEvent(SavePublicEventDraftCommand command, String ifMatch) {
        authorization.require(command.getOperatorId(), "PUBLIC_EVENT","public-event:edit");

        validateOperationsSave(command);
        PublicEvent current = lifecycle.lockedEvent(command.getId());
        if(Integer.valueOf(1).equals(current.getPublishStatus())) authorization.require(command.getOperatorId(), "PUBLIC_EVENT","public-event:publish");
        boolean notifyActionableChange = Integer.valueOf(1).equals(current.getPublishStatus())
                && Integer.valueOf(0).equals(current.getLifecycleStatus());
        List<TimelineFactBO> previousTimeline = notifyActionableChange
                ? timelineService.listTimelinesByTarget(TargetType.EXAM, current.getId()) : List.of();
        long version = current.getContractVersion() == null ? 1L : current.getContractVersion();
        StrongEtag.require(ifMatch, "public-event", current.getId(), version);
        PublicEvent exam = examConverter.toOperationsEntity(command);
        exam.setId(current.getId());
        exam.setPublishStatus(current.getPublishStatus());
        exam.setLifecycleStatus(current.getLifecycleStatus());
        saveOperationsChildren(exam, command);
        if (Integer.valueOf(1).equals(exam.getPublishStatus())) lifecycle.validatePublish(exam);
        PublicEvent saved = examInfoMapper.selectForUpdate(exam.getId());
        notifications.refreshEventReminder(saved);
        if (notifyActionableChange) {
            notifications.enqueuePublicEventActionableChanges(saved, previousTimeline,
                    timelineService.listTimelinesByTarget(TargetType.EXAM, saved.getId()));
        }
        lifecycle.invalidateEventAfterCommit(exam.getId());
        managementAudit.operation(UUID.randomUUID().toString(),command.getOperatorId(),"replacePublicEvent","PUBLIC_EVENT",String.valueOf(saved.getId()),LocalDateTime.now(ZoneOffset.UTC));
        return details.load(saved);
    }

    private void saveOperationsChildren(PublicEvent exam, SavePublicEventDraftCommand command) {
        Long id = exam.getId();
        eventContentService.saveSections(TargetType.EXAM, id, command.getSections());
        eventContentService.prepareActions(TargetType.EXAM, id, command.getActions());
        timelineService.replaceTimelines(ReplaceTimelineCommand.builder()
                .targetType(TargetType.EXAM).targetId(id).timelines(command.getTimeline()).build());
        mediaService.replaceAttachmentLinks(TargetType.EXAM, id, command.getAttachmentLinks());
        eventContentService.saveActions(TargetType.EXAM, id, command.getActions());
        eventContentService.validateCover(TargetType.EXAM, id, command.getCoverAttachmentId());
        exam.setCoverAttachmentId(command.getCoverAttachmentId());
        if (examInfoMapper.saveOperationsFields(exam) != 1) throw operationDenied("公共事项保存失败");
    }

    private void validateOperationsSave(SavePublicEventDraftCommand command) {
        if (command == null || command.getOperatorId() == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        if (!command.isCanonicalFullReplacement() || command.getTitle() == null
                || command.getTimeline() == null || command.getSections() == null || command.getActions() == null
                || command.getAttachmentLinks() == null || command.getContactsJson() == null)
            throw ContractProblemException.badRequest("PublicEventDraft不完整");
    }

    private ContractProblemException operationDenied(String message) { return ContractProblemException.conflict("conflict", message); }
}
