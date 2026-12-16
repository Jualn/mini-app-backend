package cn.jualn.miniapp.module.report.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.media.api.MediaEvidencePolicy;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.report.api.ReportTargetAuthorization;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Evidence access and takedown both require an existing case on the exact target. */
@Service
@RequiredArgsConstructor
public class ReportTargetAccess implements ReportTargetAuthorization, MediaEvidencePolicy {
    private final ReportMapper reports;
    private final CurrentAuthorization authorization;
    private final GrowthManagementTargets targets;
    private final GrowthRecordAccess growth;

    private boolean allows(String type, long id, long actor, String... permissions) {
        // Report's supported case types must not expand when Content adds a management type.
        if (!("post".equals(type) || "comment".equals(type)) || reports.selectAdminCase(type, id) == null) {
            return false;
        }
        var link = targets.link(type, id);
        return link == null
                ? authorization.current(actor).allowsWork("REPORT_HANDLE", "REPORT", permissions)
                : growth.allowedAdmin(link.postId(), actor, "REPORT_HANDLE", permissions);
    }

    public boolean mayRead(String type, long id, long actor) {
        return allows(type, id, actor, "report:read");
    }

    @Override
    public boolean mayReadEvidence(TargetType type, long id, long actor) {
        return type == TargetType.POST ? mayRead("post", id, actor)
                : type == TargetType.COMMENT && mayRead("comment", id, actor);
    }

    @Override
    public boolean mayDispose(String type, long id, long actor) {
        return allows(type, id, actor, "report:read", "report:handle", "report:target-dispose");
    }

    @Override
    public void requireDisposal(String type, long id, long actor) {
        if (!mayDispose(type, id, actor)) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        // Register final current-authorization revalidation with the existing transaction lease.
        if (!targets.require(type, id, actor, "REPORT_HANDLE", "report:read", "report:handle", "report:target-dispose")) {
            authorization.requireWork(actor, "REPORT_HANDLE", "REPORT", "report:read", "report:handle", "report:target-dispose");
        }
    }
}
