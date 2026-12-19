package cn.jualn.miniapp.module.officialcontent.service.management;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.officialcontent.api.OfficialContentSafetyChecks;
import cn.jualn.miniapp.module.officialcontent.mapper.OfficialContentMapper;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentCategory;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentDetail;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** A status-only action reviews saved facts outside the transaction and never rebinds media. */
@Service
@RequiredArgsConstructor
public class OfficialPublication {
    private final CurrentAuthorization authorization;
    private final OfficialContentMapper mapper;
    private final MediaQueries mediaQueries;
    private final OfficialPublicationWriter publicationWriter;
    private final OfficialContentSafetyChecks safety;

    @Transactional(propagation = Propagation.NEVER)
    public OfficialContentDetail changeState(long id, OfficialPublicationAction action, String ifMatch) {
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        action.requireAuthorization(authorization, actor);
        var saved = mapper.selectById(id);
        if (saved == null) throw ContractProblemException.notFound("Content is unavailable");
        StrongEtag.require(ifMatch, "official-content", id, saved.getRevision());
        if (action == OfficialPublicationAction.UNPUBLISH && "DRAFT".equals(saved.getPublishStatus()))
            throw ContractProblemException.conflict("official-content-state-conflict", "Cannot unpublish a draft");
        var attachments = mediaQueries.listLinkedAttachments(TargetType.OFFICIAL_CONTENT, id);
        if (action == OfficialPublicationAction.PUBLISH && !"PUBLISHED".equals(saved.getPublishStatus())) {
            authorization.require(actor, "OFFICIAL_CONTENT", "media:read");
            var images = attachments.stream().filter(a -> !Objects.equals(a.getId(), saved.getVideoAttachmentId())).map(AttachmentMetadata::getId).toList();
            var candidate = new SaveOfficialContentCommand(saved.getTitle(), saved.getSummary(), saved.getBody(), saved.getPublisher(),
                    OfficialContentCategory.valueOf(saved.getCategory()), OfficialContentStatus.PUBLISHED, images, saved.getVideoAttachmentId());
            var links = OfficialContentCandidate.validate(candidate, mediaQueries);
            if (links.size() != attachments.size()) throw OfficialContentSafetyChecks.unavailable();
            safety.text(actor, saved.getTitle() + "\n" + saved.getSummary() + "\n" + saved.getPublisher() + "\n" + saved.getBody());
            safety.media(actor, id, attachments);
        }
        var committed = publicationWriter.commit(actor, id, action, ifMatch, saved.getRevision());
        return OfficialContentDetail.from(committed, attachments);
    }
}
