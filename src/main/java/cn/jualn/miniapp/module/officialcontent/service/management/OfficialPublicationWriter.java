package cn.jualn.miniapp.module.officialcontent.service.management;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.admin.operation.service.AdminOperationLogService;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.officialcontent.entity.OfficialContent;
import cn.jualn.miniapp.module.officialcontent.mapper.OfficialContentMapper;
import java.time.LocalDateTime;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Only state changes: no attachment rebinding, content edit, notification or artificial approval. */
@Service
@RequiredArgsConstructor
public class OfficialPublicationWriter {
    private final OfficialContentMapper mapper;
    private final CurrentAuthorization authorization;
    private final AdminOperationLogService audit;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OfficialContent commit(long actor, long id, OfficialPublicationAction action, String ifMatch, long checkedRevision) {
        action.requireAuthorization(authorization, actor);
        var value = mapper.lock(id);
        if (value == null)
            throw new ContractProblemException(HttpStatus.NOT_FOUND, "/problems/not-found", "Content is unavailable");
        StrongEtag.require(ifMatch, "official-content", id, value.getRevision());
        if (value.getRevision() != checkedRevision)
            throw new ContractProblemException(HttpStatus.PRECONDITION_FAILED, "/problems/precondition-failed",
                    "Content changed during safety checks");
        String desired = action.desiredStatus();
        String before = value.getPublishStatus();
        if (!Set.of("DRAFT", "PUBLISHED", "UNPUBLISHED").contains(before)
                || (action == OfficialPublicationAction.UNPUBLISH && "DRAFT".equals(before)))
            throw ContractProblemException.conflict("official-content-state-conflict", "Cannot unpublish a draft");
        if (desired.equals(before)) return value;
        var now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE).withNano(0);
        value.setPublishStatus(desired);
        value.setRevision(Math.addExact(value.getRevision(), 1L));
        value.setUpdatedBy(actor);
        value.setUpdatedAt(now);
        if (action == OfficialPublicationAction.PUBLISH && value.getPublishedAt() == null) value.setPublishedAt(now);
        if (mapper.updatePublication(value) != 1) throw new IllegalStateException("Official publication update failed");
        audit.recordOfficialContentStatus(actor, id, before, desired);
        return value;
    }
}
