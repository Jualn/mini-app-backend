package cn.jualn.miniapp.module.person.model.roster;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Confirmation and review decisions. Field order and omission of absent review are part of the command digest. */
public record RosterImportCommand(String reason, String verificationReference, Boolean confirmSource, String planId,
                                  List<Integer> skipRows, @JsonInclude(JsonInclude.Include.NON_NULL) ReviewDecision review) {
    public RosterImportCommand(String reason, String verificationReference, Boolean confirmSource, String planId,
                               List<Integer> skipRows) {
        this(reason, verificationReference, confirmSource, planId, skipRows, null);
    }

    public RosterImportCommand(String reason, String verificationReference, Boolean confirmSource, String planId) {
        this(reason, verificationReference, confirmSource, planId, List.of());
    }

    public record ReviewDecision(List<MissingMemberDecision> decisions) {}
    public record MissingMemberDecision(String membershipId, String action, String basis) {}
}
