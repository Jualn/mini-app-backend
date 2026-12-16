package cn.jualn.miniapp.module.person.web;

import cn.jualn.miniapp.module.person.model.LocalMembership.LocalHistory;
import cn.jualn.miniapp.module.person.model.LocalMembership.OrganizationMemberPage;
import cn.jualn.miniapp.module.person.model.LocalMembership;
import cn.jualn.miniapp.module.person.model.PersonFactHistory;
import cn.jualn.miniapp.module.person.model.PersonFactPage;
import cn.jualn.miniapp.module.person.model.PersonIdentity;
import cn.jualn.miniapp.module.person.model.PersonMemberships;
import cn.jualn.miniapp.module.person.model.PersonOrganization;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant;
import cn.jualn.miniapp.module.person.model.PersonSummary;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;

public final class PersonConverter {
    private PersonConverter() {}
    public static PersonVO.LocalMembership localMembership(LocalMembership b) {
        return new PersonVO.LocalMembership(b.personId(),b.organizationId(),b.verification(),b.presence(),b.membershipId(),time(b.validFrom()),b.version(),b.verifiedByUserId(),time(b.verifiedAt()),b.realName(),b.personStatus());
    }
    public static PersonVO.OrganizationMemberPage organizationMembers(OrganizationMemberPage b) {
        return new PersonVO.OrganizationMemberPage(b.organizationId(),b.coverage(),b.items().stream().map(PersonConverter::localMembership).toList(),b.page(),b.pageSize(),b.totalItems(),time(b.evaluatedAt()));
    }
    public static PersonVO.LocalHistory localHistory(LocalHistory b) {
        return new PersonVO.LocalHistory(b.changeId(),b.personId(),b.organizationId(),b.operation(),localMembership(b.before()),localMembership(b.after()),b.operatorUserId(),time(b.recordedAt()),b.reason(),b.verificationReference(),b.source());
    }
    public static String time(LocalDateTime value) { return value==null?null:DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value.atOffset(ZoneOffset.UTC)); }
    public static PersonVO.Identity identity(PersonIdentity b) {
        var r=b.currentRecord();var record=r==null?null:new PersonVO.IdentityRecord(r.recordId(),r.identityKind(),r.stageId(),r.status(),time(r.validFrom()),time(r.validUntil()));
        return new PersonVO.Identity(b.personId(),b.verification(),b.presence(),record,b.version(),b.lastChangeId(),b.verifiedByUserId(),time(b.verifiedAt()));
    }
    public static PersonVO.Memberships memberships(PersonMemberships b) {
        return new PersonVO.Memberships(b.personId(),b.verification(),b.currentMemberships()==null?null:b.currentMemberships().stream().map(m->new PersonVO.Member(m.membershipId(),m.organizationId(),time(m.validFrom()),time(m.validUntil()))).toList(),b.version(),b.lastChangeId(),b.verifiedByUserId(),time(b.verifiedAt()),
                b.knownMemberships()==null?null:b.knownMemberships().stream().map(m->new PersonVO.Member(m.membershipId(),m.organizationId(),time(m.validFrom()),time(m.validUntil()))).toList(),b.knownMembershipsCoverage());
    }
    public static PersonVO.Organization organization(PersonOrganization b) { return new PersonVO.Organization(b.organizationId(),b.name(),b.description(),b.status(),b.version(),time(b.createdAt()),time(b.updatedAt()),b.type()); }
    public static PersonVO.Scope scope(PersonScopeGrant grant) {
        var target = grant.target();
        var actions = grant.actionSet();
        return new PersonVO.Scope(grant.scopeGrantId(), grant.granteeUserId(), grant.mode(),
                target == null ? null : new PersonVO.ScopeTarget(target.type(), target.personId(), target.organizationId()),
                actions == null ? null : new PersonVO.ScopeActions(actions.domain(), actions.actions()),
                grant.status(), time(grant.validFrom()), time(grant.validUntil()), grant.grantedByUserId(),
                grant.reason(), grant.verificationReference(), grant.source(), grant.authorityGrantId(),
                grant.version(), time(grant.revokedAt()), grant.revokedByUserId(), grant.revokeReason());
    }
    public static PersonVO.Summary summary(PersonSummary b) { return new PersonVO.Summary(b.personId(),b.realName(),b.status(),b.identityVerification(),b.membershipVerification(),b.disambiguation()); }
    public static <T,R> PersonVO.History<R> history(PersonFactHistory<T> b,Function<T,R> convert) { return new PersonVO.History<>(b.changeId(),b.personId(),b.operation(),convert.apply(b.before()),convert.apply(b.after()),b.operatorUserId(),time(b.recordedAt()),b.reason(),b.verificationReference(),b.source()); }
    public static <T,R> PersonVO.Page<R> page(PersonFactPage<T> b,Function<T,R> convert) { return new PersonVO.Page<>(b.items().stream().map(convert).toList(),b.page(),b.pageSize(),b.totalItems()); }
}
