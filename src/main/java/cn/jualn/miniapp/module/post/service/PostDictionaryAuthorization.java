package cn.jualn.miniapp.module.post.service;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PostDictionaryAuthorization {
    private final CurrentAuthorization authorization;

    public void read() {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "POST", "post-dictionary:read");
    }

    public void write(long actor) {
        authorization.require(actor, "POST", "post-dictionary:manage");
        if (AdminStpUtil.STP_LOGIC.getLoginIdAsLong() != actor) {
            throw ContractProblemException.forbidden("无权限访问");
        }
    }
}
