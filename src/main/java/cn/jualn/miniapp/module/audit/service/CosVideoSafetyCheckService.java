package cn.jualn.miniapp.module.audit.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.ArticleSafetyChecks;
import cn.jualn.miniapp.module.audit.entity.MediaVideoAudit;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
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
    @Override public void requirePassed(MediaAttachmentBO attachment,long operatorId) {
        if(!Boolean.TRUE.equals(attachment.getVerified()) || !"VIDEO".equals(attachment.getKind())
                || attachment.getId()==null || attachment.getId()<=0 || attachment.getSizeBytes()==null || attachment.getSizeBytes()<=0
                || attachment.getObjectKey()==null || attachment.getObjectKey().isBlank()) throw ArticleSafetyChecks.unavailable("视频附件尚未通过基础核验，请检查文件并重新上传。");
        // Basic technical verification permits playback without optional deep inspection or moderation.
        if(!policy.isEnabled()) return;
        if(attachment.getDurationSeconds()==null || !Double.isFinite(attachment.getDurationSeconds())
                || attachment.getDurationSeconds()<=0) throw ArticleSafetyChecks.unavailable("视频缺少可用的时长信息，暂时无法发起安全审核。");
        if(attachment.getDurationSeconds()>10000d*policy.getSnapshotIntervalSeconds()) throw ArticleSafetyChecks.unavailable("视频时长超出当前审核范围，请缩短视频后再上传。");
        var row=ensure(attachment.getId(),attachment.getObjectKey(),attachment.getSizeBytes(),operatorId);
        switch (row.getState() == null ? "" : row.getState()) {
            case "PASS" -> { return; }
            case "REJECT" -> throw ContractProblemException.conflict("content-rejected", "视频未通过内容安全审核，请更换视频后再提交。");
            case "PENDING", "SUBMITTING", "RUNNING" -> throw ArticleSafetyChecks.unavailable("视频审核尚在处理，请等待审核完成后再提交。");
            case "REVIEW" -> throw ArticleSafetyChecks.unavailable("视频审核返回需复核，暂时无法确认通过。");
            case "FAILED" -> throw ArticleSafetyChecks.unavailable("视频审核执行失败，请联系管理员查看审核任务。");
            default -> throw ArticleSafetyChecks.unavailable("暂时无法确认视频审核结果，请联系管理员查看审核任务。");
        }
    }
    private MediaVideoAudit ensure(long attachmentId,String objectKey,long sizeBytes,long operatorId) {
        if (!policy.isPolicyConfigured()) throw ArticleSafetyChecks.unavailable("视频审核服务尚未就绪，请联系管理员核对审核配置。");
        if (attachmentId <= 0 || operatorId <= 0 || sizeBytes <= 0 || objectKey == null
                || !objectKey.matches("article/retained/[0-9]+/[A-Za-z0-9-]+")) {
            throw ArticleSafetyChecks.unavailable("视频附件尚未通过基础核验，请检查文件并重新上传。");
        }
        var row=new MediaVideoAudit(); row.setAttachmentId(attachmentId); row.setObjectKey(objectKey); row.setSizeBytes(sizeBytes);
        row.setBucket(cos.getBucket()); row.setRegion(cos.getRegion()); row.setBizType(policy.getBizType());
        row.setSnapshotIntervalSeconds(policy.getSnapshotIntervalSeconds()); row.setOperatorId(operatorId);
        row.setPolicyKey(policyKey()); row.setDeadlineAt(LocalDateTime.now(ZoneId.of("Asia/Shanghai")).plusMinutes(policy.getDeadlineMinutes()));
        try {
            return writer.reserve(row);
        } catch (DataAccessException failure) {
            var problem = ArticleSafetyChecks.unavailable("暂时无法创建或读取视频审核任务，请联系管理员。");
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
