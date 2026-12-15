package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.bo.PersonBO.Action;
import cn.jualn.miniapp.module.person.bo.PersonBO.Domain;
import cn.jualn.miniapp.module.person.bo.PersonBO.Scope;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;

import java.time.LocalDateTime;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.person.PersonProblems.missing;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Person fact permissions evaluated at the caller’s established authority time. */
@Service
@RequiredArgsConstructor
public class PersonFactAccess {
    private final PersonMapper mapper;
    private final PersonFactReaders readers;
    private final PersonAuthentication authentication;
    private final PersonOrganizations organizationFacts;
    private final cn.jualn.miniapp.module.person.service.roster.RosterAccess rosterAccess;

    private final cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper managed;

    void requireNotSelf(long actor, String person) {
        if (managed.everBound(person, actor)) {
            throw cn.jualn.miniapp.module.person.PersonProblems.problem(
                    org.springframework.http.HttpStatus.FORBIDDEN, "person-self-governance-forbidden");
        }
    }

    void localAccess(long actor, String organization, boolean write, LocalDateTime now) {
        if (rosterAccess != null && (write ? rosterAccess.canManage(actor,organization,now) : rosterAccess.canRead(actor,organization,now))) return;
        requireGeneralLocalAccess(actor, organization, write, now);
    }

    void requireGeneralLocalAccess(long actor, String organization, boolean write, LocalDateTime now) {
        capability(actor, Domain.ORGANIZATION, false, now);
        if (write) capability(actor, Domain.ORGANIZATION, true, now);
        if (!readers.localOrganizationDuty(actor, organization, write, now))
            organizationFacts.organizationScope(actor, organization, write ? Action.MAINTAIN : Action.READ, now);
        organizationFacts.org(organization);
    }

    void capability(long actor, Domain domain, boolean write, LocalDateTime at) {
        authentication.require(actor, domain.name(), domain == Domain.IDENTITY ? (write ? "identity:map-manage" : "identity:read") : (write ? "organization:map-manage" : "organization:read"), at);
    }

    void person(long actor, String person, Domain domain, Action action, PersonReadContext c, LocalDateTime now) {
        var decision = readers.authorizeAt(actor, person, domain, action, c, now);
        if (decision.decision() == PersonFactReaders.Decision.INDETERMINATE) throw unavailable();
        if (decision.decision() != PersonFactReaders.Decision.ALLOW) throw missing();
    }

    boolean effective(PersonRows.Scope s, LocalDateTime now) {
        return PersonFactReaders.live(s, now) && ("ROOT_OWNER".equals(s.getSource()) || PersonFactReaders.live(mapper.scope(s.getAuthorityGrantId()), now));
    }

}
