package cn.jualn.miniapp.module.user.service.management;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Display projection of an Authorization decision, never a source of grants. */
public record AccountManagement(boolean canUseAdmin, List<String> managementKinds, List<String> dutyCodes) {
    public static AccountManagement from(Decision decision) {
        var kinds = new ArrayList<String>();
        if (decision.canUseAdmin()) {
            if (decision.grants().stream().anyMatch(g -> decision.owns(g.assignmentId()))) kinds.add("ROOT");
            if (decision.grants().stream().anyMatch(g -> g.dutyCode() != null)) kinds.add("DUTY");
            if (decision.delegationEligible()) kinds.add("DELEGATION");
        }
        return new AccountManagement(decision.canUseAdmin(), List.copyOf(kinds), decision.grants().stream()
                .map(g -> g.dutyCode()).filter(Objects::nonNull).distinct().sorted().toList());
    }
}
