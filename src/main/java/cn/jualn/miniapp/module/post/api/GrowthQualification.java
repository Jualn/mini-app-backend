package cn.jualn.miniapp.module.post.api;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

/** Current Person facts supplied by the Person owner, never inferred from the Post author. */
public interface GrowthQualification {
    record Organization(String organizationId, String name, List<String> allowedRecordTypes) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    record Context(String personId, OffsetDateTime evaluatedAt, List<Organization> organizations) {}
    Context context(long actor);
    String currentPerson(long actor);
    record Memberships(String personId, Set<String> branches) {}
    Memberships memberships(long actor);
    Set<String> activeBranches(List<String> organizations);
    boolean member(long actor, String organization);
    boolean organizationActive(String organization);
    String requirePublisher(long actor, String organization, String type);
    void guard(long actor);
}
