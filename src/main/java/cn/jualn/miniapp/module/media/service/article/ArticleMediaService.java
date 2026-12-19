package cn.jualn.miniapp.module.media.service.article;

import cn.jualn.miniapp.module.article.service.access.ArticleAuthorization;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.module.media.entity.MediaUploadRecord;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper;
import cn.jualn.miniapp.module.media.model.ArticleUploadFile;
import cn.jualn.miniapp.module.media.model.UploadGrant;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.service.attachment.AttachmentMapping;
import cn.jualn.miniapp.module.media.service.attachment.AttachmentReplay;
import cn.jualn.miniapp.module.media.service.inspection.ArticleDocumentInspector;
import cn.jualn.miniapp.module.media.service.inspection.ManagedArticleMediaInspector;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadRecordService;
import cn.jualn.miniapp.module.media.service.upload.UploadGrants;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.third.cos.service.CosService;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ArticleMediaService {
    private final MediaAttachmentMapper attachments;
    private final MediaUploadRecordMapper uploads;
    private final AttachmentMapping converter;
    private final CosService cos;
    private final MediaUploadRecordService lifecycle;
    private final ArticleMediaWriter writer;
    private final ManagedArticleMediaInspector inspector;
    private final ArticleAuthorization authorization;

    public void authorizeWrite() {
        authorization.require(ArticleAuthorization.Capability.MEDIA);
    }

    public void authorizeRead() {
        authorization.require(ArticleAuthorization.Capability.MEDIA_READ);
    }

    public boolean handles(String kind, String url) {
        String key = cos.resolveManagedObjectKey(url);
        return "VIDEO".equals(kind) || (key != null && key.startsWith("article/"));
    }

    public UploadGrant upload(List<ArticleUploadFile> files, long operator) {
        if (authorization.require(ArticleAuthorization.Capability.MEDIA) != operator)
            throw new IllegalStateException("Upload operator mismatch");
        if (files == null || files.isEmpty() || files.size() > 9) StrictJsonFields.invalid("#/files", "Use 1..9 files");
        List<String> keys = new ArrayList<>();
        for (var file : files) {
            if (file == null || file.fileName() == null || StrictJsonFields.blank(file.fileName()) || StrictJsonFields.length(file.fileName()) > 255
                    || file.sizeBytes() < 1 || !("IMAGE".equals(file.kind()) ? Set.of("image/jpeg", "image/png", "image/webp").contains(file.contentType()) && file.sizeBytes() <= 10485760L
                    : "VIDEO".equals(file.kind()) ? "video/mp4".equals(file.contentType()) && file.sizeBytes() <= 209715200L
                    : ArticleDocumentInspector.isDocument(file.kind()) && ArticleDocumentInspector.type(file.kind(), file.fileName()).equals(file.contentType()) && file.sizeBytes() <= ArticleDocumentInspector.MAX_BYTES))
                StrictJsonFields.invalid("#/files", "Invalid file declaration");
            keys.add("article/upload/" + operator + "/" + UUID.randomUUID() + switch (file.contentType()) {
                case "image/jpeg" -> ".jpg";
                case "image/png" -> ".png";
                case "image/webp" -> ".webp";
                case "application/pdf" -> ".pdf";
                case "application/msword" -> ".doc";
                case ArticleDocumentInspector.DOCX -> ".docx";
                default -> ".mp4";
            });
        }
        var credential = cos.generateExactUploadCredential(keys);
        if (credential == null || credential.getTmpSecretId() == null || credential.getTmpSecretId().isBlank()
                || credential.getTmpSecretKey() == null || credential.getTmpSecretKey().isBlank()
                || credential.getSessionToken() == null || credential.getSessionToken().isBlank()
                || credential.getExpiredTime() == null || credential.getExpiredTime() <= Instant.now().getEpochSecond()
                || !keys.equals(credential.getObjectKeys()))
            throw ContractProblemException.externalServiceUnavailable("Article upload credentials are incomplete");
        writer.pending(keys, files, operator);
        return UploadGrants.from(credential);
    }

    public AttachmentMetadata register(String kind, String name, String url, long operator) {
        return prepareRegistration(kind, name, url, operator).get();
    }

    public Supplier<AttachmentMetadata> prepareRegistration(String kind, String name, String url, long operator) {
        if (authorization.require(ArticleAuthorization.Capability.MEDIA) != operator)
            throw new IllegalStateException("Registration operator mismatch");

        if (!Set.of("IMAGE", "VIDEO", "PDF", "WORD").contains(kind)
                || name == null
                || StrictJsonFields.blank(name)
                || StrictJsonFields.length(name) > 200)
            StrictJsonFields.invalid("#", "Invalid Article attachment");

        String source = cos.resolveManagedObjectKey(url);

        if (source == null || !(source.startsWith("article/upload/" + operator + "/")
                || source.startsWith("article/retained/" + operator + "/")))
            StrictJsonFields.invalid("#/url", "Use this administrator's managed Article upload");

        var upload = uploads.selectOne(new LambdaQueryWrapper<MediaUploadRecord>().eq(MediaUploadRecord::getObjectKey, source));

        if (upload != null && !source.equals(upload.getObjectKey()))
            StrictJsonFields.invalid("#/url", "Object keys are case sensitive");

        if (upload != null && upload.getBoundAttachmentId() != null) {
            var existing = attachments.selectById(upload.getBoundAttachmentId());
            AttachmentReplay.requireSame(existing, kind, name);
            return () -> {
                var current = attachments.lock(upload.getBoundAttachmentId());
                AttachmentReplay.requireSame(current, kind, name);
                AttachmentReplay.requireReplayable(current);
                return converter.toMetadata(current);
            };
        }
        ArticleMediaWriter.requirePending(upload, operator);

        if (!kind.equals(upload.getDeclaredKind()))
            StrictJsonFields.invalid("#/kind", "Attachment kind differs from upload declaration");

        if (ArticleDocumentInspector.isDocument(kind) && (!ArticleDocumentInspector.type(kind, StrictJsonFields.trim(name)).equals(upload.getDeclaredContentType())
                || !ArticleDocumentInspector.type(kind, source).equals(upload.getDeclaredContentType())))
            StrictJsonFields.invalid("#/name", "Document extension must match the declared format");

        String snapshot = "article/retained/" + operator + "/" + UUID.randomUUID();
        // Persist cleanup responsibility before the remote copy; no lost response creates an untracked object.
        lifecycle.recordPending(operator, TargetType.ARTICLE, List.of(snapshot), LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusDays(1));
        cos.copyObject(source, snapshot);
        var metadata = inspector.inspect(snapshot, kind, upload.getDeclaredContentType(), upload.getDeclaredSizeBytes());
        return () -> converter.toMetadata(writer.register(operator, source, snapshot, kind, StrictJsonFields.trim(name), metadata));
    }

    public List<AttachmentMetadata> requireAttachments(Map<Long, String> references) {
        if (references.isEmpty()) return List.of();
        var values = attachments.selectBatchIds(references.keySet());
        if (values.size() != references.size()) invalidReference();
        for (var value : values) {
            if (Boolean.TRUE.equals(value.getDeleted()) || "CANDIDATE".equals(value.getRetention()) && (value.getExpiresAt() == null
                    || !value.getExpiresAt().isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))
                    || !Boolean.TRUE.equals(value.getRegistered())
                    || !Boolean.TRUE.equals(value.getVerified())
                    || value.getObjectKey() == null
                    || !value.getObjectKey().startsWith("article/retained/")
                    || !references.get(value.getId()).equals(value.getKind())
                    || value.getSizeBytes() == null
                    || value.getSizeBytes() <= 0
                    || !("IMAGE".equals(value.getKind()) ? Set.of("image/jpeg", "image/png", "image/webp").contains(value.getContentType()) && value.getSizeBytes() <= 10485760L
                    && value.getWidth() != null && value.getWidth() > 0 && value.getHeight() != null && value.getHeight() > 0
                    : ArticleDocumentInspector.isDocument(value.getKind()) ? ArticleDocumentInspector.type(value.getKind(), value.getOriginalName()).equals(value.getContentType()) && value.getSizeBytes() <= ArticleDocumentInspector.MAX_BYTES
                    : "VIDEO".equals(value.getKind()) && "video/mp4".equals(value.getContentType()) && value.getSizeBytes() <= 209715200L
                    && ((value.getWidth() == null && value.getHeight() == null && value.getDurationSeconds() == null)
                    || (value.getWidth() != null && value.getWidth() > 0 && value.getHeight() != null && value.getHeight() > 0
                    && value.getDurationSeconds() != null && Double.isFinite(value.getDurationSeconds()) && value.getDurationSeconds() > 0))))
                invalidReference();
        }
        Map<Long, AttachmentMetadata> ordered = new HashMap<>();
        converter.toMetadataList(values).forEach(a -> ordered.put(a.getId(), a));
        return references.keySet().stream().map(ordered::get).toList();
    }

    public List<AttachmentMetadata> requireDocuments(List<Long> ids) {
        var refs = new LinkedHashMap<Long, String>();
        if (ids.isEmpty()) return List.of();
        var rows = attachments.selectBatchIds(ids);
        if (rows.size() != ids.size()) invalidReference();
        for (var row : rows) {
            if (!ArticleDocumentInspector.isDocument(row.getKind())) invalidReference();
            refs.put(row.getId(), row.getKind());
        }
        var values = requireAttachments(refs).stream().collect(
                Collectors.toMap(AttachmentMetadata::getId, Function.identity()));
        return ids.stream().map(values::get).toList();
    }

    private void invalidReference() {
        throw ContractProblemException.validation(new ContractProblemException.Violation("body", "#/body", "INVALID_REFERENCE", "Use registered and verified Article media of the correct kind"));
    }
}
