package cn.jualn.miniapp.module.authorization.service.governance;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;

public record DutyRecipientPage(String evaluatedAt, String catalogVersion, String authorizationVersion,
                               List<RecipientOption> items, String nextCursor) {

    public record RecipientOption(String candidateId, String bindingState,
            @JsonInclude(JsonInclude.Include.ALWAYS) String userId,
            @JsonInclude(NON_NULL) String nickname, @JsonInclude(NON_NULL) RecipientPerson person,
            boolean selectable, String unavailableReason) {}
    @JsonInclude(NON_NULL)
    public record RecipientPerson(String personId, String realName, List<RecipientOrganization> organizations) {}
    public record RecipientOrganization(String organizationId, String name, String distinguishingLabel) {}
}
