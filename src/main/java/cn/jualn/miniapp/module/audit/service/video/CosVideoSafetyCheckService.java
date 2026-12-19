package cn.jualn.miniapp.module.audit.service.video;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks.Reason;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks;
import cn.jualn.miniapp.module.audit.api.VideoSafetyChecks;
import cn.jualn.miniapp.module.audit.entity.MediaVideoAudit;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.third.cos.config.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service @RequiredArgsConstructor
public class CosVideoSafetyCheckService implements VideoSafetyChecks {
    private final CosVideoAuditWriter writer;
    private final CosProperties cos;
    private final CosVideoAuditProperties policy;

    @Override public void reserve(long attachmentId,String objectKey,long sizeBytes,long operatorId) {
        if(policy.isEnabled()) ensure(attachmentId,objectKey,sizeBytes,operatorId);
    }
    @Override public void requirePassed(AttachmentMetadata attachment,long operatorId) {
        if(!Boolean.TRUE.equals(attachment.getVerified()) || !"VIDEO".equals(attachment.getKind())
                || attachment.getId()==null || attachment.getId()<=0 || attachment.getSizeBytes()==null || attachment.getSizeBytes()<=0
                || attachment.getObjectKey()==null || attachment.getObjectKey().isBlank()) throw ArticleSafetyChecks.unavailable(Reason.VIDEO_NOT_VERIFIED, "The video has not passed attachment verification. Check the file and upload it again.");
        // Basic technical verification permits playback without optional deep inspection or moderation.
        if(!policy.isEnabled()) return;
        if(attachment.getDurationSeconds()==null || !Double.isFinite(attachment.getDurationSeconds())
                || attachment.getDurationSeconds()<=0) throw ArticleSafetyChecks.unavailable(Reason.VIDEO_METADATA_UNAVAILABLE, "The video duration could not be determined. A duration is required before safety review can start.");
        if(attachment.getDurationSeconds()>10000d*policy.getSnapshotIntervalSeconds()) throw ArticleSafetyChecks.unavailable(Reason.VIDEO_DURATION_EXCEEDED, "The video exceeds the duration covered by the current safety review policy.");
        var row=ensure(attachment.getId(),attachment.getObjectKey(),attachment.getSizeBytes(),operatorId);
        switch (row.getState() == null ? "" : row.getState()) {
            case "PASS" -> { return; }
            case "REJECT" -> throw ContractProblemException.conflict("content-rejected", "The video did not pass the safety review. Replace it before submitting again.");
            case "PENDING", "SUBMITTING", "RUNNING" -> throw ArticleSafetyChecks.unavailable(Reason.VIDEO_REVIEW_PENDING, "The video safety review is still pending. Submit again after the review is complete.");
            case "REVIEW" -> throw ArticleSafetyChecks.unavailable(Reason.VIDEO_REVIEW_REQUIRED, "The video safety decision requires review. A passing decision is not available yet.");
            case "FAILED" -> throw ArticleSafetyChecks.unavailable(Reason.VIDEO_REVIEW_UNAVAILABLE, "The video safety review failed. Contact support to check the review task.");
            default -> throw ArticleSafetyChecks.unavailable(Reason.VIDEO_REVIEW_UNAVAILABLE, "The video safety review outcome is unknown. Contact support to check the review task.");
        }
    }
    private MediaVideoAudit ensure(long attachmentId,String objectKey,long sizeBytes,long operatorId) {
        if (!policy.isPolicyConfigured()) throw ArticleSafetyChecks.unavailable(Reason.VIDEO_REVIEW_UNAVAILABLE, "The video safety service is not ready. Contact support.");
        if (attachmentId <= 0 || operatorId <= 0 || sizeBytes <= 0 || objectKey == null
                || !objectKey.matches("article/retained/[0-9]+/[A-Za-z0-9-]+")) {
            throw ArticleSafetyChecks.unavailable(Reason.VIDEO_NOT_VERIFIED, "The video has not passed attachment verification. Check the file and upload it again.");
        }
        var row=new MediaVideoAudit(); row.setAttachmentId(attachmentId); row.setObjectKey(objectKey); row.setSizeBytes(sizeBytes);
        row.setBucket(cos.getBucket()); row.setRegion(cos.getRegion()); row.setBizType(policy.getBizType());
        row.setSnapshotIntervalSeconds(policy.getSnapshotIntervalSeconds()); row.setOperatorId(operatorId);
        row.setPolicyKey(policyKey()); row.setDeadlineAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusMinutes(policy.getDeadlineMinutes()));
        try {
            return writer.reserve(row);
        } catch (DataAccessException failure) {
            var problem = ArticleSafetyChecks.unavailable(Reason.VIDEO_REVIEW_UNAVAILABLE, "The video safety review task could not be created or retrieved. Contact support.");
            problem.initCause(failure);
            throw problem;
        }
    }
    public String policyKey() {
        String value=String.join("\n","ci-video-v1",cos.getBucket(),cos.getRegion(),policy.getBizType(),policy.getPolicyRevision(),
                String.valueOf(policy.getSnapshotIntervalSeconds()),"10000","audio=1");
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
