package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.media.entity.MediaAttachment;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.media.model.ProfileMediaSnapshot;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.ReplaceAttachments;
import cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls;
import cn.jualn.miniapp.module.media.service.growth.GrowthMediaService;
import cn.jualn.miniapp.module.media.service.upload.AttachmentScope;
import cn.jualn.miniapp.module.media.service.upload.MediaObjectKeys;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadRecordService;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.third.cos.service.CosService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Media preparation, binding and durable deletion intent. Read facts and access policy are separate.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentLifecycle implements MediaService {
    private final AttachmentMapping mediaConverter;
    private final MediaAttachmentMapper mediaAttachmentMapper;
    private final SubjectExistenceService targetValidator;
    private final CosService cosService;
    private final GrowthMediaService growth;
    private final ObjectProvider<MediaDeliveryUrls> deliveryUrls;
    private final MediaUploadRecordService uploadRecordService;

    private String deliveryUrl(String key) {
        return MediaObjectKeys.isCommunityRetained(key) ? deliveryUrls.getObject().forKey(key) : cosService.buildPublicUrl(key);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void replaceAttachments(ReplaceAttachments replacement) {
        Long userId = UserContext.getUserId();
        Long targetId = replacement.getTargetId();
        TargetType targetType = replacement.getTargetType();
        List<AttachmentDeclaration> attachments = replacement.getAttachments() == null
                ? List.of()
                : replacement.getAttachments();
        long start = System.currentTimeMillis();
        log.debug("[MediaService.replaceAttachments][开始] userId={}, targetType={}, targetId={}", userId, targetType, targetId);

        AttachmentScope.requireTargetId(targetId);
        AttachmentScope.assertTargetTypeAllowed(targetType);

        targetValidator.assertExists(targetType, targetId);
        List<MediaAttachment> existingAttachments = mediaAttachmentMapper.selectList(
                new LambdaQueryWrapper<MediaAttachment>()
                        .select(MediaAttachment::getId, MediaAttachment::getType, MediaAttachment::getObjectKey, MediaAttachment::getUrl)
                        .eq(MediaAttachment::getTargetType, targetType.getCode())
                        .eq(MediaAttachment::getTargetId, targetId));
        attachments = normalizeAttachments(targetType, userId, attachments, existingAttachments);
        replacement.setAttachments(attachments);
        Set<String> retainedObjectKeys = attachments.stream()
                .map(AttachmentDeclaration::getObjectKey)
                .filter(StringUtils::hasText)
                .collect(java.util.stream.Collectors.toSet());
        List<String> removedObjectKeys = existingAttachments.stream()
                .map(MediaAttachment::getObjectKey)
                .filter(StringUtils::hasText)
                .filter(objectKey -> !retainedObjectKeys.contains(objectKey))
                .distinct()
                .toList();
        Set<String> existingObjectKeys = existingAttachments.stream()
                .map(MediaAttachment::getObjectKey)
                .filter(StringUtils::hasText)
                .collect(java.util.stream.Collectors.toSet());
        List<String> newObjectKeys = retainedObjectKeys.stream()
                .filter(objectKey -> !existingObjectKeys.contains(objectKey))
                .toList();
        uploadRecordService.bindPending(userId, targetType, targetId, newObjectKeys);

        List<MediaAttachment> mediaAttachments = mediaConverter.toMediaAttachmentList(replacement);
        Set<Long> retainedIds = new HashSet<>();
        Set<String> identities = new HashSet<>();
        for (MediaAttachment incoming : mediaAttachments) {
            String identity = incoming.getType() + ":" + (StringUtils.hasText(incoming.getObjectKey())
                    ? incoming.getObjectKey() : incoming.getUrl());
            if (!identities.add(identity))
                throw ContractProblemException.conflict("conflict", "同一附件不能重复添加");
            MediaAttachment existing = existingAttachments.stream()
                    .filter(old -> Objects.equals(old.getType(), incoming.getType()))
                    .filter(old -> StringUtils.hasText(incoming.getObjectKey())
                            ? Objects.equals(old.getObjectKey(), incoming.getObjectKey())
                            : Objects.equals(old.getUrl(), incoming.getUrl()))
                    .filter(old -> !retainedIds.contains(old.getId())).findFirst().orElse(null);
            if (existing == null) {
                incoming.setId(null);
                if (mediaAttachmentMapper.insert(incoming) != 1) throw ContractProblemException.serviceUnavailable("新增附件失败");
            } else {
                incoming.setId(existing.getId());
                retainedIds.add(existing.getId());
                if (mediaAttachmentMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<MediaAttachment>()
                        .set(MediaAttachment::getUrl, incoming.getUrl())
                        .set(MediaAttachment::getObjectKey, incoming.getObjectKey())
                        .set(MediaAttachment::getOriginalName, incoming.getOriginalName())
                        .set(MediaAttachment::getSortOrder, incoming.getSortOrder())
                        .eq(MediaAttachment::getId, existing.getId())
                        .eq(MediaAttachment::getTargetType, targetType.getCode())
                        .eq(MediaAttachment::getTargetId, targetId)) != 1) throw ContractProblemException.serviceUnavailable("更新附件失败");
            }
        }
        List<Long> removedIds = existingAttachments.stream().map(MediaAttachment::getId)
                .filter(id -> !retainedIds.contains(id)).toList();
        if (!removedIds.isEmpty()) {
            try {
                mediaAttachmentMapper.delete(new LambdaQueryWrapper<MediaAttachment>()
                        .eq(MediaAttachment::getTargetType, targetType.getCode())
                        .eq(MediaAttachment::getTargetId, targetId)
                        .in(MediaAttachment::getId, removedIds));
            } catch (DataIntegrityViolationException e) {
                throw ContractProblemException.conflict("conflict", "附件仍被参与入口引用，请同时修改对应参与入口");
            }
        }
        deleteObjectsAfterCommit(removedObjectKeys, targetType, targetId);

        log.debug("[MediaService.replaceAttachments][完成] userId={}, targetType={}, targetId={}, count={}, costMs={}",
                userId, targetType, targetId, attachments.size(), System.currentTimeMillis() - start);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public AttachmentMetadata registerAttachment(String kind, String name, String url, Long operatorId) {
        throw ContractProblemException.validation(
                new ContractProblemException.Violation("header", "Idempotency-Key", "REQUIRED", "Use the idempotent attachment registration operation"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void replaceAttachmentLinks(TargetType targetType, Long targetId, List<AttachmentLink> links) {
        AttachmentScope.requireTargetId(targetId);
        if (targetType != TargetType.ACTIVITY && targetType != TargetType.EXAM && targetType != TargetType.OFFICIAL_CONTENT && targetType != TargetType.ARTICLE) {
            throw ContractProblemException.badRequest("附件目标类型不支持");
        }
        List<AttachmentLink> values = links == null ? List.of() : links;
        if (values.size() > 100) throw ContractProblemException.conflict("conflict", "附件最多100项");
        Set<Long> ids = new HashSet<>();
        for (AttachmentLink link : values) {
            if (link == null || link.attachmentId() == null || link.attachmentId() <= 0
                    || link.displayOrder() == null || link.displayOrder() < 0
                    || !ids.add(link.attachmentId())) {
                throw ContractProblemException.conflict("conflict", "附件引用或展示顺序不合法");
            }
        }
        Map<Long, AttachmentMetadata> attachments = new HashMap<>();
        if (!ids.isEmpty())
            mediaConverter.toMetadataList(mediaAttachmentMapper.selectByIds(ids)).forEach(a -> attachments.put(a.getId(), a));
        if (attachments.size() != ids.size()) throw ContractProblemException.notFound("附件不存在");
        if (targetType != TargetType.ARTICLE && attachments.values().stream().anyMatch(a -> "VIDEO".equals(a.getKind()))) {
            throw ContractProblemException.badRequest("附件目标类型不支持");
        }
        var existingIds = mediaAttachmentMapper.selectLinked(targetType.getCode(), targetId).stream()
                .map(MediaAttachment::getId).collect(java.util.stream.Collectors.toSet());
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        for (Long id : ids.stream().sorted().toList()) {
            MediaAttachment entity = mediaAttachmentMapper.lock(id);
            if (entity == null || !Boolean.TRUE.equals(entity.getRegistered()) || Boolean.TRUE.equals(entity.getDeleted()))
                throw ContractProblemException.notFound("附件不存在");
            if (!existingIds.contains(id) && !Objects.equals(entity.getRegisteredBy(), actor))
                throw ContractProblemException.forbidden("Only the uploader can add a new attachment reference");
            if ("CANDIDATE".equals(entity.getRetention())) {
                if (!entity.getExpiresAt().isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))
                    throw ContractProblemException.conflict("attachment-candidate-expired", "Candidate expired");
                if (!Boolean.TRUE.equals(entity.getVerified()))
                    throw ContractProblemException.conflict("attachment-not-ready", "Candidate has not passed technical verification");
                uploadRecordService.retainCandidate(entity);
                if (mediaAttachmentMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<MediaAttachment>()
                        .set(MediaAttachment::getRetention, "FORMAL").set(MediaAttachment::getExpiresAt, null)
                        .eq(MediaAttachment::getId, id).eq(MediaAttachment::getRetention, "CANDIDATE")) != 1)
                    throw new IllegalStateException("Candidate adoption failed");
            }
        }
        mediaAttachmentMapper.deleteLinks(targetType.getCode(), targetId);
        values.stream().sorted(Comparator.comparingInt(AttachmentLink::displayOrder)
                        .thenComparing(AttachmentLink::attachmentId))
                .forEach(link -> mediaAttachmentMapper.insertLink(targetType.getCode(), targetId,
                        link.attachmentId(), link.displayOrder()));
    }

    @Override
    public String resolveOwnedUploadUrl(TargetType targetType, String objectKey) {
        Long userId = AttachmentScope.requireUserId();
        AttachmentScope.assertTargetTypeAllowed(targetType);
        if (!StringUtils.hasText(objectKey)) {
            throw ContractProblemException.conflict("conflict", "objectKey 不能为空");
        }
        String normalizedKey = objectKey.trim();
        if ((targetType == TargetType.POST || targetType == TargetType.COMMENT) && !normalizedKey.startsWith(MediaObjectKeys.retainedPrefix(targetType, userId)))
            throw ContractProblemException.conflict("conflict", "Community images require a private verified snapshot");
        String expectedPrefix = MediaObjectKeys.uploadPrefix(targetType, userId);
        if ((!normalizedKey.startsWith(expectedPrefix) && !uploadRecordService.isVerified(userId, targetType, normalizedKey)) || normalizedKey.contains("..")) {
            throw ContractProblemException.conflict("conflict", "objectKey 不属于当前用户或业务类型");
        }
        return deliveryUrl(normalizedKey);
    }

    @Override
    public List<AttachmentDeclaration> prepareNewAttachments(TargetType type, List<AttachmentDeclaration> items) {
        return normalizeAttachments(type, AttachmentScope.requireUserId(), items == null ? List.of() : items, List.of());
    }

    @Override
    public String prepareOwnedImage(TargetType type, String key) {
        return uploadRecordService.prepareVerified(AttachmentScope.requireUserId(), type, key, "IMAGE");
    }

    @Override
    public ProfileMediaSnapshot prepareProfileSnapshot(String objectKey) {
        String snapshotKey = prepareOwnedImage(TargetType.USER, objectKey);
        return new ProfileMediaSnapshot(snapshotKey, cosService.buildPublicUrl(snapshotKey));
    }

    @Override
    public void bindPendingUploads(TargetType targetType, Long targetId, Collection<String> objectKeys) {
        if (CollectionUtils.isEmpty(objectKeys)) {
            return;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw ContractProblemException.serviceUnavailable("上传记录必须在业务事务内绑定");
        }
        uploadRecordService.bindPending(AttachmentScope.requireUserId(), targetType, targetId, objectKeys);
    }

    @Override
    public List<AttachmentDeclaration> prepareAttachments(TargetType type, Long id, List<AttachmentDeclaration> items) {
        AttachmentScope.requireTargetId(id);
        AttachmentScope.assertTargetTypeAllowed(type);
        var existing = mediaAttachmentMapper.selectList(new LambdaQueryWrapper<MediaAttachment>()
                .eq(MediaAttachment::getTargetType, type.getCode()).eq(MediaAttachment::getTargetId, id));
        if (items == null || items.stream().anyMatch(item -> item == null || item.getUrl() == null || item.getUrl().isBlank()
                || item.getUrl().length() > 512 || (item.getObjectKey() != null && item.getObjectKey().length() > 512)
                || (item.getOriginalName() != null && item.getOriginalName().length() > 255)
                || (item.getSortOrder() != null && (item.getSortOrder() < 0 || item.getSortOrder() > 127))))
            throw ContractProblemException.conflict("conflict", "Invalid attachment declaration");
        return normalizeAttachments(type, AttachmentScope.requireUserId(), items, existing);
    }

    private List<AttachmentDeclaration> normalizeAttachments(
            TargetType targetType,
            Long userId,
            List<AttachmentDeclaration> attachments,
            List<MediaAttachment> existingAttachments) {
        String expectedPrefix = userId == null ? null : MediaObjectKeys.uploadPrefix(targetType, userId);
        List<AttachmentDeclaration> normalized = new ArrayList<>(attachments.size());
        for (AttachmentDeclaration item : attachments) {
            if (item == null || item.getType() == null) {
                throw ContractProblemException.conflict("conflict", "附件类型不能为空");
            }
            if (item.getType() == MediaType.URL) {
                if (!StringUtils.hasText(item.getUrl()) || !item.getUrl().startsWith("https://")) {
                    throw ContractProblemException.conflict("conflict", "附件外链必须使用 HTTPS");
                }
                normalized.add(AttachmentDeclaration.builder()
                        .type(MediaType.URL)
                        .url(item.getUrl().trim())
                        .originalName(item.getOriginalName())
                        .sortOrder(item.getSortOrder())
                        .build());
                continue;
            }

            String objectKey = StringUtils.hasText(item.getObjectKey()) ? item.getObjectKey().trim() : null;
            if (objectKey == null) {
                objectKey = existingAttachments.stream()
                        .filter(existing -> StringUtils.hasText(existing.getObjectKey()))
                        .filter(existing -> Objects.equals(existing.getUrl(), item.getUrl()))
                        .map(MediaAttachment::getObjectKey)
                        .findFirst()
                        .orElse(null);
            }
            if (objectKey == null) {
                boolean existingLegacyUrl = existingAttachments.stream()
                        .filter(existing -> !StringUtils.hasText(existing.getObjectKey()))
                        .anyMatch(existing -> Objects.equals(existing.getUrl(), item.getUrl()));
                // MIGRATION: 仅允许继续保留目标上已存在的历史 URL，禁止新请求借 URL 绕过 objectKey 校验。
                if (!existingLegacyUrl || !cosService.isManagedPublicUrl(item.getUrl())) {
                    throw ContractProblemException.conflict("conflict", "COS 附件缺少合法 objectKey");
                }
                log.warn("[MediaService.normalizeAttachments][兼容历史URL] targetType={}, userId={}",
                        targetType, userId);
                normalized.add(item);
                continue;
            }
            if (growth.reserved(objectKey))
                throw ContractProblemException.conflict("conflict", "Growth media cannot be referenced as ordinary attachments");
            final String originalKey = objectKey;
            String validatedObjectKey = objectKey;
            boolean alreadyAttachedToTarget = existingAttachments.stream()
                    .anyMatch(existing -> Objects.equals(existing.getObjectKey(), originalKey));
            boolean ownedNewUpload = (expectedPrefix != null && validatedObjectKey.startsWith(expectedPrefix)) || uploadRecordService.isVerified(userId, targetType, validatedObjectKey);
            if ((!alreadyAttachedToTarget && !ownedNewUpload) || validatedObjectKey.contains("..")) {
                throw ContractProblemException.conflict("conflict", "objectKey 不属于当前用户或业务类型");
            }

            boolean needsPrivateSnapshot = (targetType == TargetType.POST || targetType == TargetType.COMMENT) && !validatedObjectKey.startsWith(MediaObjectKeys.retainedPrefix(targetType, userId));
            if (!alreadyAttachedToTarget && (needsPrivateSnapshot || !uploadRecordService.isVerified(userId, targetType, validatedObjectKey))) {
                if (TransactionSynchronizationManager.isActualTransactionActive())
                    throw ContractProblemException.conflict("conflict", "Media must be verified before saving");
                validatedObjectKey = uploadRecordService.prepareVerified(userId, targetType, validatedObjectKey,
                        switch (item.getType()) {
                            case IMAGE -> "IMAGE";
                            case PDF -> "PDF";
                            case WORD -> "WORD";
                            default -> "LINK";
                        });
            }
            if (!alreadyAttachedToTarget)
                uploadRecordService.requireVerifiedKind(userId, targetType, validatedObjectKey, item.getType());
            normalized.add(AttachmentDeclaration.builder()
                    .type(item.getType())
                    .objectKey(validatedObjectKey)
                    .url(deliveryUrl(validatedObjectKey))
                    .originalName(item.getOriginalName())
                    .sortOrder(item.getSortOrder())
                    .build());
        }
        return normalized;
    }

    @Override
    public void deleteObjectsAfterCommit(Collection<String> objectKeys, TargetType targetType, Long targetId) {
        if (CollectionUtils.isEmpty(objectKeys)) {
            return;
        }
        List<String> keysToDelete = objectKeys.stream()
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
        keysToDelete.forEach(objectKey -> uploadRecordService.requestDeletion(objectKey, targetType, targetId));
    }

}
