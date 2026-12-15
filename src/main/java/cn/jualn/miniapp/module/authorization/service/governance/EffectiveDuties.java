package cn.jualn.miniapp.module.authorization.service.governance;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Source;
import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;

@JsonInclude(NON_NULL)
public record EffectiveDuties(String userId, String authorizationVersion, String catalogVersion, String evaluatedAt,
                              List<EffectiveDuty> items, String nextCursor) {

    @JsonInclude(NON_NULL)
    public record EffectiveDuty(String dutyCode, Target target, boolean effective, String reason, Source source,
                                String expiresAt, List<Target> audienceTargets) {
    }
}
