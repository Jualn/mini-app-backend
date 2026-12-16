package cn.jualn.miniapp.module.person.model;

import java.time.LocalDateTime;
import java.util.List;

/** All current memberships are known only after verification; registered cycles alone are not exhaustive. */
public record PersonMemberships(String personId, Verification verification, List<Member> currentMemberships,
                                String version, String lastChangeId, String verifiedByUserId, LocalDateTime verifiedAt,
                                List<Member> knownMemberships, String knownMembershipsCoverage) {
    public PersonMemberships {
        if (currentMemberships != null) currentMemberships = List.copyOf(currentMemberships);
        if (knownMemberships != null) knownMemberships = List.copyOf(knownMemberships);
    }

    public record Member(String membershipId, String organizationId, LocalDateTime validFrom, LocalDateTime validUntil) {}
    public record MemberInput(String organizationId, LocalDateTime validUntil) {}

    public record MembershipChange(Verification verification, List<MemberInput> memberships,
                                   String reason, String verificationReference) {
        public MembershipChange {
            if (memberships != null) memberships = List.copyOf(memberships);
        }
    }
}
