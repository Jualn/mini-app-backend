package cn.jualn.miniapp.config;

import cn.jualn.miniapp.module.admin.auth.service.AdminRequestAccess;

import cn.dev33.satoken.stp.StpInterface;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sa-Token 管理端动态权限提供器。
 */
@Component
@RequiredArgsConstructor
public class SaPermissionProvider implements StpInterface {

    private final CurrentAuthorization authorization;

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        var decision = loadAdmin(loginId, loginType);
        return decision == null ? List.of() : authorization.candidates(decision);
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        var decision = loadAdmin(loginId, loginType);
        if (decision == null || !decision.canUseAdmin()) return List.of();
        return decision.grants().stream().map(RbacModels.Grant::roleCode).distinct().toList();
    }

    private RbacModels.Decision loadAdmin(Object loginId, String loginType) {
        if (!AdminStpUtil.LOGIN_TYPE.equals(loginType) || loginId == null) {
            return null;
        }
        try {
            long actor = Long.parseLong(loginId.toString());
            var candidate = AdminRequestAccess.candidate(actor);
            return candidate != null ? candidate : authorization.current(actor);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
