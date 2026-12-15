package cn.jualn.miniapp.module.authorization.service.duty;

import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.model.DutyOperations;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
/** Structural target validation comes from the formal template, never a parallel role dictionary. */
public final class PlatformDutyPolicy {
    private PlatformDutyPolicy() {}
    public static boolean matches(UnifiedDutyCatalog.Template t, UnifiedModels.Selection s) {
        var target = s.target();
        if (!t.dutyCode().equals(s.dutyCode()) || target == null || !t.targetTypes().contains(target.type())) return false;
        boolean shape = switch (target.type()) {
            case "PLATFORM" -> target.personId() == null && target.organizationId() == null;
            case "PERSON" -> target.personId() != null && target.organizationId() == null;
            case "ORGANIZATION" -> target.personId() == null && target.organizationId() != null;
            default -> false;
        };
        return shape && (s.audienceTargets() == null || DutyOperations.audience(t.dutyCode()));
    }
}
