package cn.jualn.miniapp.module.admin.operation.service.history;

import cn.jualn.miniapp.module.admin.operation.mapper.AdminAuditMapper;
import cn.jualn.miniapp.module.admin.operation.service.AuditTime;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A recorded source proves partial history only, not complete coverage or an active permission. */
final class AuditCoverage {
    private AuditCoverage() {}

    static boolean isDutySource(String source) {
        return SOURCES.contains(source);
    }

    static List<AdminAuditPage.Coverage> forKind(String kind, List<AdminAuditMapper.SourceStart> rows) {
        var starts = rows.stream().collect(Collectors.toMap(
                AdminAuditMapper.SourceStart::source, AdminAuditMapper.SourceStart::availableSince));
        var sources = "DUTY".equals(kind) ? SOURCES
                : Stream.concat(OPERATIONS.stream(), starts.keySet().stream()).distinct().sorted().toList();
        return sources.stream().map(source -> {
            var since = starts.get(source);
            return new AdminAuditPage.Coverage(source, since == null ? "UNAVAILABLE" : "PARTIAL",
                    since == null ? null : AuditTime.wire(since));
        }).toList();
    }

    private static final List<String> SOURCES=List.of("ROLE_ASSIGNMENT","DUTY","QUALIFICATION","SCOPE","DELEGATION","BINDING","MEMBERSHIP");
    // Known instrumented commands, not a claim of enabled permissions or complete historical coverage.
    private static final List<String> OPERATIONS=List.of(
        "grantUserRoleAssignment",
        "revokeUserRoleAssignment",
        "grantDelegationAuthority",
        "commitDutyChange",
        "createManagedPerson",
        "updateManagedPersonName",
        "changeManagedPersonLifecycle",
        "updatePersonMajorClassRegistration",
        "createPersonIdentifier",
        "changePersonIdentifier",
        "createUserPersonBinding",
        "reassociateUserPersonBinding",
        "endUserPersonBinding",
        "changePersonIdentity",
        "replacePersonMemberships",
        "changeOrganizationMemberFact",
        "grantPersonManagementScope",
        "revokePersonManagementScope",
        "createPersonOrganization",
        "updatePersonOrganization",
        "putManagedMentorProfile",
        "changeMentorQualification",
        "commitPartyRosterImport",
        "correctPartyRosterEntry",
        "muteAdminAccount",
        "banAdminAccount",
        "restoreAdminAccount",
        "resolveAdminReportCase",
        "actOnAdminManagedContent",
        "decideAdminSafetyReview",
        "createArticle",
        "replaceArticle",
        "publishArticle",
        "unpublishArticle",
        "createArticleCategory",
        "replaceArticleCategory",
        "createOfficialContent",
        "replaceOfficialContent",
        "publishOfficialContent",
        "unpublishOfficialContent",
        "createActivity",
        "replaceActivity",
        "publishActivity",
        "unpublishActivity",
        "cancelActivity",
        "endActivity",
        "createPublicEvent",
        "replacePublicEvent",
        "publishPublicEvent",
        "unpublishPublicEvent",
        "cancelPublicEvent",
        "endPublicEvent",
        "createPostCategory",
        "editPostCategory",
        "createPostTopic",
        "editPostTopic",
        "createLearningTask",
        "updateLearningTask",
        "publishLearningTask",
        "addLearningTaskAssignments",
        "adjustLearningTaskDeadline",
        "cancelLearningTask",
        "closeLearningTask",
        "revokeLearningTaskAssignment",
        "reviewLearningTaskSubmission",
        "reviewPointApplication",
        "reversePointGrant",
        "decidePointAcceptance");
}
