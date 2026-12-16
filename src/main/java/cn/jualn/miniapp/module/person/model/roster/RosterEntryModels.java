package cn.jualn.miniapp.module.person.model.roster;

import cn.jualn.miniapp.module.person.model.PersonIdentity;
import com.fasterxml.jackson.annotation.JsonInclude;

public final class RosterEntryModels {
    private RosterEntryModels() {}

    public record Correction(String realName,String studentNumber,String majorClass,String expectedStageId,
                             String baselineStatus,String reason,String verificationReference) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entry(String rosterEntryId,String organizationId,String realName,String studentNumberMasked,String majorClass,
                        String expectedStageId,String baselineStatus,String sourceReference,String version,String personId,String accountBindingState,
                        PersonIdentity personIdentity) {
        @com.fasterxml.jackson.annotation.JsonProperty public String sourceEffect() {return "TRACE_ONLY";}
    }
    public record EntryQuery(String organizationId,String linkState,String stageId,String baselineStatus,String q,String identityVerification) {}
}
