package cn.jualn.miniapp.module.media.service.upload;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import java.util.Set;

/** Scope of ordinary attachment and upload operations; not authorization to access a subject. */
public final class AttachmentScope {
    private AttachmentScope() {}

    private static final Set<TargetType> MEDIA_SUPPORTED_TYPES = Set.of(TargetType.OFFICIAL_CONTENT, TargetType.POST, TargetType.ACTIVITY, TargetType.EXAM, TargetType.COMMENT, TargetType.USER);

    public static Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }

    public static void assertTargetTypeAllowed(TargetType targetType) {
        if (!MEDIA_SUPPORTED_TYPES.contains(targetType)) {
            throw ContractProblemException.badRequest("附件目标类型不支持");
        }
    }

    public static void requireTargetId(Long targetId) {
        if (targetId == null) {
            throw ContractProblemException.conflict("conflict", "targetId 不能为空");
        }
    }
}
