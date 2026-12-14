package cn.jualn.miniapp.module.media.service;

import cn.jualn.miniapp.common.document.DocumentInspector;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.media.bo.PointMaterialBO.*;
import cn.jualn.miniapp.module.media.mapper.LearningMaterialMapper;
import cn.jualn.miniapp.module.audit.service.*;
import cn.jualn.miniapp.module.audit.bo.AuditMediaCheckBO;
import cn.jualn.miniapp.module.audit.enums.*;
import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import cn.jualn.miniapp.third.cos.config.CosProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.http.HttpMethodName;

import java.nio.file.Path;
import java.time.*;
import java.util.*;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reuses exact private COS transport and format parsers; supplies LearningTask safety and strict codec proof.
 */
@Slf4j
@Service
public class LearningMaterialStorage {
    private final CosPointMaterialProvider transport;
    private final ManagedArticleMediaInspector inspector;
    private final String bucket;
    private final COSClient cos;
    private final LearningMaterialMapper files;
    private final AuditLogService logs;
    private final AuditService audits;
    private final UserWechatIdentityService users;
    private final TransactionTemplate tx;
    private final Clock clock;


    public LearningMaterialStorage(COSClient cos, CosProperties properties, ObjectMapper json, ManagedArticleMediaInspector inspector,
                                   LearningMaterialMapper files, AuditLogService logs, AuditService audits, UserWechatIdentityService users, PlatformTransactionManager manager,
                                   @Value("${app.learning-task.private-bucket:}") String bucket, Clock clock) {
        this.cos = cos;
        this.bucket = bucket;
        this.inspector = inspector;
        this.files = files;
        this.logs = logs;
        this.audits = audits;
        this.users = users;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
        this.transport = new CosPointMaterialProvider(cos, properties, json, this::safe, bucket, inspector);
    }

    public List<String> kinds() {
        if (bucket == null || bucket.isBlank()) return List.of();
        transport.requireReady();
        return configuredKinds();
    }

    public List<String> configuredKinds() {
        if (bucket == null || bucket.isBlank()) return List.of();
        return List.of("IMAGE", "PDF", "WORD", "VIDEO");
    }

    public Credentials credentials(String upload, List<String> keys, LocalDateTime expiryUtc) {
        return transport.credentials(upload, keys, expiryUtc);
    }

    public void inspect(String source, String retained, long actor, Declaration declaration) {
        transport.retainAndInspect(source, retained, actor, declaration, "VIDEO".equals(declaration.kind()) ? 209715200 : 10485760);
    }

    public Access access(String retained, LocalDateTime expiryUtc) {
        return transport.access(retained, expiryUtc);
    }

    public void delete(String key) {
        transport.delete(key);
    }

    private record Reservation(long audit, boolean submit) {
    }

    private void safe(long owner, String retained, Path snapshot, Declaration declaration) {
        if ("PDF".equals(declaration.kind()) || "WORD".equals(declaration.kind())) {
            String detail;
            try {
                var inspection = new DocumentInspector().inspect(
                        snapshot, declaration.contentType(), new DocumentInspector.Budget());
                if (inspection.linkTargets().isEmpty()) return;
                detail = "External hyperlinks are not permitted in private learning materials.";
            } catch (DocumentInspector.Rejected failure) {
                detail = failure.getMessage();
            } catch (DocumentInspector.Busy failure) {
                throw PointMaterialProblems.unavailable(PointMaterialProblems.Dependency.PRIVATE_MEDIA);
            }
            throw ContractProblemException.validation(
                    new ContractProblemException.Violation("body", "#/url", "INVALID_VALUE", detail));
        }
        if ("VIDEO".equals(declaration.kind())) {
            try {
                inspector.video(snapshot, declaration.sizeBytes());
                return;
            } catch (java.io.IOException failure) {
                throw PointMaterialProblems.unavailable(PointMaterialProblems.Dependency.PRIVATE_MEDIA);
            }
        }
        if (!"IMAGE".equals(declaration.kind())) return;
        String openid = users.getMiniOpenid(owner);
        if (openid == null || openid.isBlank())
            throw PointMaterialProblems.unavailable(PointMaterialProblems.Dependency.CONTENT_SAFETY);
        Reservation reservation = tx.execute(status -> {
            var row = files.retained(retained);
            if (row == null || row.getOwnerUserId() != owner || !"UPLOADING".equals(row.getState()))
                throw PointMaterialProblems.unavailable(PointMaterialProblems.Dependency.CONTENT_SAFETY);
            if (row.getSafetyAuditLogId() != null) return new Reservation(row.getSafetyAuditLogId(), false);
            long audit = logs.reservePrivateMaterial(owner, AuditScene.LEARNING_TASK_MATERIAL);
            if (files.audit(row.getFileId(), audit) != 1)
                throw new IllegalStateException("Private image reservation was not accepted");
            return new Reservation(audit, true);
        });
        if (reservation.submit()) {
            String url = cos.generatePresignedUrl(bucket, retained, Date.from(clock.instant().plusSeconds(900)), HttpMethodName.GET).toExternalForm();
            if (!url.startsWith("https://"))
                throw PointMaterialProblems.unavailable(PointMaterialProblems.Dependency.PRIVATE_MEDIA);
            audits.doMediaCheck(AuditMediaCheckBO.builder().auditLogId(reservation.audit()).auditScene(AuditScene.LEARNING_TASK_MATERIAL)
                    .targetId(owner).mediaType(MediaType.IMAGE).mediaUrl(url).openid(openid).scene(3).build());
        }
        long until = System.nanoTime() + 10_000_000_000L;
        do {
            Integer result = logs.privateMaterialResult(owner, reservation.audit(), AuditScene.LEARNING_TASK_MATERIAL);
            if (Integer.valueOf(AuditStatus.PASS.getCode()).equals(result)) return;
            if (Integer.valueOf(AuditStatus.REJECT.getCode()).equals(result))
                throw PointMaterialService.invalidReference("uploadId");
            if (System.nanoTime() >= until)
                throw PointMaterialProblems.unavailable(PointMaterialProblems.Dependency.CONTENT_SAFETY);
            try {
                Thread.sleep(100);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw PointMaterialProblems.unavailable(PointMaterialProblems.Dependency.CONTENT_SAFETY);
            }
        } while (true);
    }
}
