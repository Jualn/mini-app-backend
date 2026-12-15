package cn.jualn.miniapp.module.authorization.service.governance;

import java.util.List;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;

public record DutyTargetPage(String evaluatedAt, String catalogVersion, String authorizationVersion,
                            List<TargetOption> items, String nextCursor) {

    public record TargetOption(Target target, String label, String distinguishingLabel) {}
}
