package cn.jualn.miniapp.module.authorization.service.governance;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;

@JsonInclude(NON_NULL)
public record DutyOptions(String evaluatedAt, String catalogVersion, boolean canViewAdvancedGovernance,
                      List<Option> items, String nextCursor) {

    @JsonInclude(NON_NULL)
    public record Option(String dutyCode, String roleCode, String namespace, List<String> permissionCodes,
                         List<Target> allowedTargets, String notAfter, String authorityId,
                         List<Target> audienceTargets) {
    }
}
