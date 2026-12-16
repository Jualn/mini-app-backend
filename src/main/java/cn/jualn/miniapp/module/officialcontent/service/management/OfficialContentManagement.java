package cn.jualn.miniapp.module.officialcontent.service.management;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import cn.jualn.miniapp.module.officialcontent.entity.OfficialContent;
import cn.jualn.miniapp.module.officialcontent.mapper.OfficialContentMapper;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentDetail;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.officialcontent.service.management.OfficialContentCandidate.invalid;

/** Draft creation and full replacement own both the saved text and the attachment handoff. */
@Service
@RequiredArgsConstructor
public class OfficialContentManagement {
    private final AdminAuditJournal managementAudit;
    private final CurrentAuthorization authorization;
    private final OfficialContentMapper mapper;
    private final MediaService mediaService;
    private final MediaQueries mediaQueries;

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public OfficialContentDetail create(SaveOfficialContentCommand command) {
        long operator = requireEditor();
        if (command.publishStatus() != OfficialContentStatus.DRAFT)
            invalid("#/publishStatus", "INVALID_VALUE", "Create as DRAFT first");
        List<AttachmentLink> links = OfficialContentCandidate.validate(command, mediaQueries);
        OfficialContent entity = new OfficialContent();
        apply(entity, command, operator);
        entity.setCreatedBy(operator);
        entity.setCreatedAt(now());
        entity.setRevision(1L);
        if (mapper.insert(entity) != 1) throw new IllegalStateException("Official content insert failed");
        replaceLinks(entity.getId(), links);
        managementAudit.operation(UUID.randomUUID().toString(), operator, "createOfficialContent", "OFFICIAL_CONTENT",
                String.valueOf(entity.getId()), LocalDateTime.now(ZoneOffset.UTC));
        return OfficialContentDetail.from(entity, mediaQueries.listLinkedAttachments(TargetType.OFFICIAL_CONTENT, entity.getId()));
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public OfficialContentDetail replace(long id, SaveOfficialContentCommand command, String ifMatch) {
        long operator = requireEditor();
        OfficialContent entity = mapper.lock(id);
        if (entity == null) throw ContractProblemException.notFound("Content is unavailable");
        managementAudit.confirmed(operator, "replaceOfficialContent", "OFFICIAL_CONTENT", Long.toString(id));
        StrongEtag.require(ifMatch, "official-content", id, entity.getRevision());
        if (command.publishStatus() == OfficialContentStatus.PUBLISHED)
            authorization.require(operator, "OFFICIAL_CONTENT", "official-content:publish");
        if ("PUBLISHED".equals(entity.getPublishStatus()) && command.publishStatus() != OfficialContentStatus.PUBLISHED)
            authorization.require(operator, "OFFICIAL_CONTENT", "official-content:unpublish");
        if (entity.getPublishedAt() != null && command.publishStatus() == OfficialContentStatus.DRAFT)
            throw ContractProblemException.conflict("official-content-state-conflict", "Published content cannot return to DRAFT");
        List<AttachmentLink> links = OfficialContentCandidate.validate(command, mediaQueries);
        apply(entity, command, operator);
        entity.setRevision(entity.getRevision() + 1);
        if (mapper.replace(entity) != 1) throw new IllegalStateException("Official content update failed");
        replaceLinks(id, links);
        managementAudit.operation(UUID.randomUUID().toString(), operator, "replaceOfficialContent", "OFFICIAL_CONTENT",
                String.valueOf(id), LocalDateTime.now(ZoneOffset.UTC));
        return OfficialContentDetail.from(entity, mediaQueries.listLinkedAttachments(TargetType.OFFICIAL_CONTENT, id));
    }

    private void replaceLinks(long id, List<AttachmentLink> links) {
        try {
            mediaService.replaceAttachmentLinks(TargetType.OFFICIAL_CONTENT, id, links);
        } catch (ContractProblemException ex) {
            invalid("#/imageAttachmentIds", "INVALID_REFERENCE", "Use registered media attachments");
        }
    }

    private long requireEditor() {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "OFFICIAL_CONTENT", "official-content:edit");
        return AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
    }

    private void apply(OfficialContent entity, SaveOfficialContentCommand command, long operator) {
        entity.setTitle(command.title().trim());
        entity.setSummary(command.summary());
        entity.setBody(command.body());
        entity.setPublisher(command.publisher().trim());
        entity.setCategory(command.category().name());
        entity.setPublishStatus(command.publishStatus().name());
        entity.setVideoAttachmentId(command.videoAttachmentId());
        entity.setUpdatedBy(operator);
        entity.setUpdatedAt(now());
        if (command.publishStatus() == OfficialContentStatus.PUBLISHED && entity.getPublishedAt() == null)
            entity.setPublishedAt(now());
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
    }
}
