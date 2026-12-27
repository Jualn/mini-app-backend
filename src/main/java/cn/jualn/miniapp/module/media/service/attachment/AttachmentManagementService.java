package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.entity.MediaAttachment;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.audit.service.history.AttachmentHistoryReader;
import cn.jualn.miniapp.module.content.service.target.AttachmentReferenceReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AttachmentManagementService {
    private final CurrentAuthorization authorization;
    @org.springframework.beans.factory.annotation.Autowired private cn.jualn.miniapp.module.article.service.access.ArticleOrganizationPolicy articleOrganizations;
    private final MediaAttachmentMapper attachments;
    private final MediaUploadRecordMapper uploads;
    private final AttachmentMapping converter;
    private final AttachmentReferenceReader references;
    private final AttachmentHistoryReader history;

    public record Page(List<AttachmentMetadata> items, int page, int pageSize, long totalItems) {
    }

    private void authorize(long actor) {
        var decision = authorization.current(actor);
        if (!decision.canUseAdmin())
            throw ContractProblemException.forbidden("Current administrator is required");
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Page list(long actor, int page, int size) {
        return list(actor, page, size, null, null);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Page list(long actor, int page, int size, String q, String kind) {
        authorize(actor);
        if (page < 1 || size < 1 || size > 100) throw AdminQuery.invalid("page/pageSize");
        String keyword = normalizeKeyword(q);
        List<String> kinds = attachmentKinds(kind);
        var decision = authorization.current(actor);
        var types = java.util.stream.Stream.of(TargetType.ACTIVITY,
                        TargetType.EXAM, TargetType.OFFICIAL_CONTENT,
                        TargetType.ARTICLE).filter(type -> decision.allows("media:read", CurrentAuthorization.namespace(type))
                        || type == TargetType.ACTIVITY && authorization.allowsActivityUpload(decision))
                .map(TargetType::getCode).toList();
        var paging = new com.baomidou.mybatisplus.extension.plugins.pagination.Page<MediaAttachment>(page, size);
        // MySQL byte-exact COS identity is not parsed by JSqlParser; count the complete authorized query.
        paging.setOptimizeCountSql(false);
        var values = attachments.selectMine(paging, actor, types,types.contains(8),
                types.contains(8)?articleOrganizations.mediaOrganizations():List.of(), keyword, kinds);
        return new Page(converter.toMetadataList(values), page, size, paging.getTotal());
    }

    private static String normalizeKeyword(String q) {
        if (q == null) return null;
        String keyword = q.strip();
        if (keyword.isEmpty() || q.codePointCount(0, q.length()) > 100)
            throw AdminQuery.invalid("q");
        return keyword;
    }

    private static List<String> attachmentKinds(String kind) {
        if (kind == null) return List.of();
        var allowed = Set.of("IMAGE", "VIDEO", "PDF", "WORD", "POSTER", "QR_CODE", "LINK");
        // Limit raw input before splitting; seven distinct canonical values cannot exceed 40 chars.
        if (kind.length() > 40) throw AdminQuery.invalid("kind");
        var values = List.of(kind.split(",", -1));
        if (values.size() > allowed.size() || new HashSet<>(values).size() != values.size()
                || !allowed.containsAll(values)) throw AdminQuery.invalid("kind");
        return values;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void delete(long actor, long id) {
        authorize(actor);
        var value = attachments.lock(id);
        if (value == null || !Boolean.TRUE.equals(value.getRegistered()) || Boolean.TRUE.equals(value.getDeleted())
                || !Objects.equals(value.getRegisteredBy(), actor) || value.getTargetType() != null || value.getTargetId() != null)
            throw ContractProblemException.notFound("Attachment unavailable");
        if (!"FORMAL".equals(value.getRetention()))
            throw ContractProblemException.conflict("attachment-not-formal", "Wait for candidate cleanup");
        if (references.inUse(id))
            throw ContractProblemException.conflict("attachment-in-use", "Attachment is referenced");
        if (history.retained(id, value.getUrl()))
            throw ContractProblemException.conflict("attachment-retained", "Attachment is retained as historical evidence");
        value.setDeleted(true);
        if (attachments.updateById(value) != 1) throw new IllegalStateException("Attachment deletion failed");
        // Tombstoned formal resource is excluded from all APIs. Remote reclamation uses existing durable upload cleanup.
        if (value.getObjectKey() != null) {
            var upload = uploads.selectForUpdate(value.getObjectKey());
            if (upload != null) {
                upload.setStatus(0);
                upload.setCleanupAfter(AttachmentReplay.now());
                upload.setCleanupStartedAt(AttachmentReplay.now());
                if (uploads.updateById(upload) != 1) throw new IllegalStateException("Deletion intent failed");
            }
        }
    }
}
