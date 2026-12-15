package cn.jualn.miniapp.module.media.service.upload;

import cn.jualn.miniapp.module.media.model.UploadGrant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.third.cos.service.CosService;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/** Issues ordinary and administrative grants and records pending uploads after COS accepts. */
@Service
@RequiredArgsConstructor
public class MediaUploadCredentials {
    private final CurrentAuthorization authorization;
    private final CosService cosService;
    private final MediaUploadRecordService uploadRecordService;

    public UploadGrant generateUploadCredential(TargetType targetType, List<String> fileNames) {
        if (targetType == TargetType.OFFICIAL_CONTENT) {
            throw ContractProblemException.badRequest("附件目标类型不支持");
        }
        return generateCredential(targetType, fileNames, AttachmentScope.requireUserId());
    }

    public UploadGrant generateAdminUploadCredential(TargetType targetType, List<String> fileNames, Long operatorId) {
        if (operatorId == null || operatorId <= 0) throw ContractProblemException.unauthorized("未登录或Token已过期");
        if (targetType != TargetType.ACTIVITY && targetType != TargetType.EXAM && targetType != TargetType.OFFICIAL_CONTENT) {
            throw ContractProblemException.badRequest("附件目标类型不支持");
        }
        if (targetType == TargetType.ACTIVITY) authorization.requireActivityUpload(operatorId);
        else authorization.require(operatorId,
                cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.namespace(targetType),
                cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions.MEDIA_WRITE);
        return generateCredential(targetType, fileNames, operatorId);
    }

    private UploadGrant generateCredential(TargetType targetType, List<String> fileNames, Long userId) {
        AttachmentScope.assertTargetTypeAllowed(targetType);
        if (CollectionUtils.isEmpty(fileNames)) {
            throw ContractProblemException.conflict("conflict", "fileNames 不能为空");
        }

        List<String> objectKeys = new ArrayList<>(fileNames.size());
        for (String fileName : fileNames) {
            objectKeys.add(
                    buildObjectKey(targetType, userId, fileName)
            );
        }
        var credential = cosService.generateUploadCredential(objectKeys);
        LocalDateTime now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        LocalDateTime cleanupAfter = credential.getExpireAt() == null
                || !credential.getExpireAt().isAfter(now)
                ? now.plusHours(2)
                : credential.getExpireAt().plusHours(1);
        uploadRecordService.recordPending(userId, targetType, objectKeys, cleanupAfter);
        return UploadGrants.from(credential);
    }

    private String buildObjectKey(TargetType type, Long userId, String fileName) {
        String safeName = sanitizeFileName(fileName);
        String nonce = UUID.randomUUID().toString().replace("-", "");
        return MediaObjectKeys.uploadPrefix(type, userId) + System.currentTimeMillis() + "_" + nonce + "_" + safeName;
    }

    private String sanitizeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw ContractProblemException.badRequest("fileName 不能为空");
        }
        String normalized = fileName.trim().replace("\\", "/");
        int slashIndex = normalized.lastIndexOf('/');
        String onlyName = slashIndex >= 0 ? normalized.substring(slashIndex + 1) : normalized;
        if (onlyName.isBlank()) {
            throw ContractProblemException.badRequest("文件名不合法");
        }

        StringBuilder cleaned = new StringBuilder();
        for (char c : onlyName.toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_') {
                cleaned.append(c);
            }
        }
        String result = cleaned.toString();
        if (result.isBlank()) {
            throw ContractProblemException.badRequest("文件名不合法");
        }
        return result.toLowerCase(Locale.ROOT);
    }
}
