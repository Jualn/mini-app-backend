package cn.jualn.miniapp.module.audit.service.review;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.audit.entity.ContentSafetyReview;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Shared per-target scope checks. Namespace-level access alone cannot authorize a growth record. */
@Service
@RequiredArgsConstructor
class ReviewTargetAccess {
    private final CommentGovernanceService commentService;
    private final GrowthManagementTargets growth;
    private final ContentSafetyAuthorization reviewAccess;

    void authorizeReview(long actor, Integer sceneCode, Long id, boolean decide) {
        AuditScene scene = AuditScene.fromCode(sceneCode);
        if (scene != AuditScene.POST && scene != AuditScene.COMMENT && scene != AuditScene.ACTIVITY) {
            throw ContractProblemException.badRequest("不支持的审核场景");
        }
        String namespace = scene == AuditScene.COMMENT
                ? commentService.managementNamespace(id) : CurrentAuthorization.namespace(scene.getTargetType());
        requireScope(scene == AuditScene.POST ? "post" : "comment", id, actor, namespace, decide);
    }

    void authorizeRound(ContentSafetyReview round, long actor, boolean decide) {
        requireScope(round.getTargetType() == 1 ? "post" : "comment",
                round.getTargetId(), actor, round.getResourceNamespace(), decide);
    }

    private void requireScope(String type, long id, long actor, String namespace, boolean decide) {
        String[] permissions = decide ? new String[]{"review:read", "review:decide"} : new String[]{"review:read"};
        if (!growth.require(type, id, actor, "POST_SAFETY_REVIEW", permissions)) {
            reviewAccess.require(actor, namespace, decide);
        }
    }
}
