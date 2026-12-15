package cn.jualn.miniapp.module.documentimport.service;

import cn.jualn.miniapp.module.documentimport.model.DocumentImportTarget;
import cn.jualn.miniapp.common.exception.ContractProblemException;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import org.springframework.stereotype.Component;

@Component
@lombok.RequiredArgsConstructor
public class DocumentImportAuthorizer {
    private final cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization authorization;
    public long requireEdit(DocumentImportTarget target) {
        long actor=AdminStpUtil.STP_LOGIC.getLoginIdAsLong();requireEdit(actor,target);return actor;
    }
    public void requireEdit(long actor,DocumentImportTarget target) {
        if(target==null) throw ContractProblemException.forbidden("无权限访问");
        boolean activity=target==DocumentImportTarget.ACTIVITY;
        authorization.require(actor, activity ? "ACTIVITY" : "PUBLIC_EVENT",
                activity ? "activity:edit" : "public-event:edit");
    }
}
