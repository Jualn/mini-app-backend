package cn.jualn.miniapp.module.person.model;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.AutomapConstructor;

/** One organization/person cycle, independent of the completeness of either collection. */
public record LocalMembership(String personId, String organizationId, Verification verification, String presence,
                              String membershipId, LocalDateTime validFrom, String version, String verifiedByUserId,
                              LocalDateTime verifiedAt, String realName, String personStatus) {
    @AutomapConstructor
    public LocalMembership {}

    public LocalMembership(String person, String organization, Verification verification, String presence,
                           String membership, LocalDateTime from, String version, String actor, LocalDateTime at) {
        this(person, organization, verification, presence, membership, from, version, actor, at, null, null);
    }

    public enum LocalMemberKind { JOIN, REMOVE, VERIFY_PRESENT, VERIFY_ABSENT }
    public record LocalMemberChange(LocalMemberKind kind, String reason, String verificationReference) {}

    public record OrganizationMemberPage(String organizationId, String coverage, List<LocalMembership> items,
                                         int page, int pageSize, long totalItems, LocalDateTime evaluatedAt) {
        public OrganizationMemberPage { items = List.copyOf(items); }
    }

    public record LocalHistory(String changeId, String personId, String organizationId, String operation,
                               LocalMembership before, LocalMembership after, String operatorUserId,
                               LocalDateTime recordedAt, String reason, String verificationReference, String source) {}
}
