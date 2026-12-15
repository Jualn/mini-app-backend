package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.api.MediaAccess;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.model.attachment.AdminAttachmentRead;
import cn.jualn.miniapp.module.media.service.article.ArticleMediaService;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadRecordService;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MediaAccessService implements MediaAccess {
    private final cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization authorization;
    private final MediaAttachmentMapper mediaAttachmentMapper;
    private final MediaQueries queries;
    private final MediaUploadRecordService uploadRecordService;
    private final ArticleMediaService articleMediaService;
    @org.springframework.beans.factory.annotation.Autowired private cn.jualn.miniapp.module.article.service.access.ArticleOrganizationPolicy articleOrganizations;

    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<AdminAttachmentRead> readAdminAttachments(List<Long> ids, long actor) {
        if (ids.isEmpty()) {
            return List.of();
        }
        try {
            var decision = authorization.current(actor);
            var metadata = queries.batchGetAttachments(ids);
            var access = mediaAttachmentMapper.selectBatchAccess(ids, actor);
            var result = new ArrayList<AdminAttachmentRead>();
            boolean articleAllowed=decision.allows("media:read","ARTICLE");
            var articleIds=ids.stream().filter(id->{var value=metadata.get(id);return value!=null && ("VIDEO".equals(value.getKind()) || value.getObjectKey()!=null && value.getObjectKey().startsWith("article/retained/") || access.stream().anyMatch(r->id.equals(r.getAttachmentId()) && Integer.valueOf(8).equals(r.getTargetType())));}).toList();
            Set<Long> articleReadable=new HashSet<>();
            RuntimeException articleFailure=null;
            if(articleAllowed && !articleIds.isEmpty()) try {articleReadable.addAll(mediaAttachmentMapper.readableArticleMedia(articleIds,actor,true,articleOrganizations.mediaOrganizations()));}catch(RuntimeException failure) {articleFailure=failure;}

            for (Long id : ids) {
                try {
                    var types = access.stream().filter(row -> id.equals(row.getAttachmentId()))
                            .map(row -> TargetType.fromCode(row.getTargetType())).toList();
                    var value = metadata.get(id);
                    boolean articleResource=articleIds.contains(id);
                    if(articleResource && articleFailure!=null) throw articleFailure;
                    if (value == null || ("CANDIDATE".equals(value.getRetention()) && !value.getExpiresAt().isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))
                            || (types.isEmpty() && !Objects.equals(value.getRegisteredBy(),actor)) || (articleResource?!articleReadable.contains(id):!reusableAllowed(decision, types)
                            && !(Objects.equals(value.getRegisteredBy(),actor) && types.contains(TargetType.ACTIVITY)
                            && authorization.allowsActivityUpload(decision)
                            && uploadRecordService.registeredPurpose(id,actor)==TargetType.ACTIVITY))) {
                        result.add(new AdminAttachmentRead(id, "UNAVAILABLE", null, null));
                        continue;
                    }
                    result.add(new AdminAttachmentRead(id, "READY", value, null));
                } catch (RuntimeException failure) {
                    AdminQuery.rethrowAuthentication(failure);
                    result.add(new AdminAttachmentRead(id,
                            AdminQuery.hidden(failure) ? "UNAVAILABLE" : "ERROR", null,
                            AdminQuery.hidden(failure) ? null : AdminQuery.problem(failure)));
                }
            }
            return List.copyOf(result);
        } catch (RuntimeException failure) {
            var problem = AdminQuery.problem(failure);
            return ids.stream().map(id -> new AdminAttachmentRead(id, "ERROR", null, problem)).toList();
        }
    }

    private boolean reusableAllowed(cn.jualn.miniapp.module.authorization.model.RbacModels.Decision decision, List<TargetType> types) {
        if (!decision.accountEligible()) {
            return false;
        }
        return types.stream().anyMatch(type -> (type == TargetType.ACTIVITY || type == TargetType.EXAM || type == TargetType.OFFICIAL_CONTENT || type == TargetType.ARTICLE)
                && decision.allows("media:read", cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.namespace(type)));
    }

    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public void authorizeAdminAttachmentRead(Long attachmentId, long actor) {
        authorizeReusableAttachment(attachmentId, actor, false);
    }

    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public void authorizeReusableRead(Long attachmentId, long actor) {
        authorizeReusableAttachment(attachmentId, actor, true);
    }

    private void authorizeReusableAttachment(Long attachmentId, long actor, boolean recheckBeforeCommit) {
        var readable = queries.getAttachment(attachmentId);
        var currentTargets = queries.listAttachmentTargets(attachmentId);
        if("VIDEO".equals(readable.getKind()) || readable.getObjectKey()!=null && readable.getObjectKey().startsWith("article/retained/") || currentTargets.stream().anyMatch(t->Integer.valueOf(8).equals(t.targetType()))) {
            // The organization policy checks the current Article media:read permission in this transaction.
            // Attachment reuse in a writer also registers the authorization check for commit.
            if (recheckBeforeCommit) {
                articleMediaService.authorizeRead();
            }
            var allowed=mediaAttachmentMapper.readableArticleMedia(List.of(attachmentId),actor,true,articleOrganizations.mediaOrganizations());
            if(!allowed.contains(attachmentId)) throw ContractProblemException.notFound("附件不存在");
            return;
        }
        if (currentTargets.isEmpty() && !Objects.equals(readable.getRegisteredBy(), actor))
            throw ContractProblemException.notFound("附件不存在");
        var decision = authorization.current(actor);
        if (!decision.accountEligible()) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        var targets = currentTargets;
        var types = new ArrayList<TargetType>();
        for (var target : targets) {
            types.add(TargetType.fromCode(target.targetType()));
        }
        if (Objects.equals(readable.getRegisteredBy(),actor) && decision.accountEligible()) {
            var purpose = uploadRecordService.registeredPurpose(attachmentId, actor);
            if (purpose==TargetType.ACTIVITY && authorization.allowsActivityUpload(decision)) {
                if (recheckBeforeCommit) authorization.requireActivityUpload(actor);
                return;
            }
            types.add(purpose);
        }
        if (!reusableAllowed(decision, types)) {
            throw ContractProblemException.forbidden("无权限访问");
        }
    }

    public void authorizeArticleMedia() { articleMediaService.authorizeRead(); }
}
