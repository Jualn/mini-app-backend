package cn.jualn.miniapp.module.documentimport.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.documentimport.model.DocumentImportTarget;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DocumentImportAuthorizer {
    private final CurrentAuthorization authorization;

    public long requireEdit(DocumentImportTarget target) {
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        requireEdit(actor, target);
        return actor;
    }

    void requireEdit(long actor, DocumentImportTarget target) {
        if (target == null) throw ContractProblemException.forbidden("无权限访问");
        boolean activity = target == DocumentImportTarget.ACTIVITY;
        authorization.require(actor, activity ? "ACTIVITY" : "PUBLIC_EVENT",
                activity ? "activity:edit" : "public-event:edit");
    }
}
