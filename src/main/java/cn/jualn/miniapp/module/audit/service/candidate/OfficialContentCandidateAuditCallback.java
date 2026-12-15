package cn.jualn.miniapp.module.audit.service.candidate;

import cn.jualn.miniapp.module.audit.api.AuditResultCallback;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import org.springframework.stereotype.Component;

/** Audit owns the immutable candidate result. Only a subsequent guarded OfficialContent write can publish it. */
@Component
@cn.jualn.miniapp.module.audit.api.AuditTarget(AuditScene.OFFICIAL_CONTENT_CANDIDATE)
public class OfficialContentCandidateAuditCallback implements AuditResultCallback {
 @Override public void onPass(Long id,Long logId) { }
 @Override public void onReject(Long id,Long logId,String reason) { }
}
