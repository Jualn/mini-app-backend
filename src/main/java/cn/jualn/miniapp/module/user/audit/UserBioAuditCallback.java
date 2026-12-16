package cn.jualn.miniapp.module.user.audit;

import cn.jualn.miniapp.module.audit.api.AuditTarget;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import org.springframework.stereotype.Component;

@Component
@AuditTarget(AuditScene.USER_BIO)
public class UserBioAuditCallback extends AbstractUserProfileAuditCallback {
}
