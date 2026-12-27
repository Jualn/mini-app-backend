package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.service.binding.PersonBindingTrust;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.post.api.GrowthQualification;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems.SourceFailure;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class PersonGrowthQualification implements GrowthQualification {
    private final PersonMapper facts;
    private final ManagedPersonMapper profiles;
    private final TransactionalAuthorization authorization;
    private static final Set<String> STAGES=Set.of("PARTY_ACTIVIST","PARTY_DEVELOPMENT_CANDIDATE","PROBATIONARY_PARTY_MEMBER","FULL_PARTY_MEMBER");

    @Override @Transactional(readOnly=true)
    public String currentPerson(long actor) {
        try {
            if(facts.corruptSource()!=0) throw GrowthProblems.source(SourceFailure.SOURCE_INTEGRITY);
            var binding=profiles.accountBinding(actor);
            if(binding==null) return null;
            if(!PersonBindingTrust.trusted(binding)) throw GrowthProblems.source(SourceFailure.BINDING_UNTRUSTED);
            if("ADMIN_MANUAL".equals(binding.getVerificationMethod()) && profiles.confirmedAdminBinding(binding.getId())!=1) throw GrowthProblems.source(SourceFailure.ADMIN_BINDING_UNCONFIRMED);
            var person=profiles.profile(binding.getPersonId());
            if(person==null) throw GrowthProblems.source(SourceFailure.PROFILE_MISSING);
            if(!"ACTIVE".equals(person.getStatus())) throw GrowthProblems.source(SourceFailure.PROFILE_INACTIVE);
            if(facts.corruptPerson(binding.getPersonId())!=0) throw GrowthProblems.source(SourceFailure.PERSON_INTEGRITY);
            return binding.getPersonId();
        } catch(DataAccessException failure) {throw GrowthProblems.source(SourceFailure.PERSON_LOOKUP, failure);}
    }
    @Override @Transactional(readOnly=true)
    public Context context(long actor) {
        try {
            String person=currentPerson(actor);var at=facts.now();
            if(person==null) return new Context(null,at.atOffset(ZoneOffset.UTC),List.of());
            var head = facts.head(person);
            var types = types(head, at);
            if (types.isEmpty()) return new Context(person, at.atOffset(ZoneOffset.UTC), List.of());
            var result = branches(person, null, head, at).entrySet().stream()
                    .map(row -> new Organization(row.getKey(), row.getValue(), types)).toList();
            return new Context(person, at.atOffset(ZoneOffset.UTC), result);
        } catch (DataAccessException failure) { throw GrowthProblems.source(SourceFailure.CONTEXT_LOOKUP, failure); }
    }

    @Override @Transactional(readOnly=true)
    public Memberships memberships(long actor) {
        try {
            var person = currentPerson(actor);
            if (person == null) return new Memberships(null, Set.of());
            var verified = branches(person, null, facts.head(person), facts.now());
            return new Memberships(person, Set.copyOf(verified.keySet()));
        } catch (DataAccessException failure) { throw GrowthProblems.source(SourceFailure.MEMBERSHIPS_LOOKUP, failure); }
    }

    @Override @Transactional(readOnly=true)
    public boolean member(long actor, String organization) {
        try {
            var person = currentPerson(actor);
            return person != null && organization != null
                    && branches(person, organization, facts.head(person), facts.now()).containsKey(organization);
        } catch (DataAccessException failure) { throw GrowthProblems.source(SourceFailure.MEMBER_LOOKUP, failure); }
    }

    private Map<String, String> branches(String person, String organization, PersonRows.Head head, LocalDateTime at) {
        boolean global = head != null && "VERIFIED".equals(head.getMembershipVerification())
                && head.getMembershipVerifiedBy() != null && head.getMembershipVerifiedAt() != null;
        var result = new TreeMap<String, String>();
        for (var row : facts.branchMemberships(person, organization)) {
            if (row.validFrom() == null || at.isBefore(row.validFrom())
                    || row.validUntil() != null && !at.isBefore(row.validUntil())) continue;
            if (global || "PRESENT".equals(row.presence()) && row.membershipId().equals(row.localCycle())
                    && row.verifiedAt() != null && row.verifiedBy() != null && row.verifiedBy() > 0)
                result.put(row.organizationId(), row.name());
        }
        return result;
    }

    @Override @Transactional(readOnly=true)
    public Set<String> activeBranches(List<String> organizations) {
        try {
            var result = new HashSet<String>();
            for (int i = 0; i < organizations.size(); i += 100)
                result.addAll(facts.activeBranches(organizations.subList(i, Math.min(i + 100, organizations.size()))));
            return Set.copyOf(result);
        } catch (DataAccessException failure) { throw GrowthProblems.source(SourceFailure.ACTIVE_BRANCHES_LOOKUP, failure); }
    }

    @Override @Transactional(readOnly=true)
    public boolean organizationActive(String id) {
        return id != null && activeBranches(List.of(id)).contains(id);
    }

    static List<String> types(PersonRows.Head head,LocalDateTime at) {
        if(head==null || !"VERIFIED".equals(head.getIdentityVerification()) || !"RECORDED".equals(head.getIdentityPresence())
            || !"ACTIVE".equals(head.getIdentityStatus()) || head.getIdentityVerifiedAt()==null || head.getIdentityVerifiedBy()==null
            || head.getIdentityValidFrom()==null || at.isBefore(head.getIdentityValidFrom()) || head.getIdentityValidUntil()!=null && !at.isBefore(head.getIdentityValidUntil())
            || !STAGES.contains(Objects.toString(head.getStageId(),""))) return List.of();
        return Set.of("PROBATIONARY_PARTY_MEMBER","FULL_PARTY_MEMBER").contains(head.getStageId())?List.of("GROWTH","POLITICAL_BIRTHDAY"):List.of("GROWTH");
    }
    @Override @Transactional(readOnly=true)
    public String requirePublisher(long actor,String org,String type) {
        var context=context(actor);
        if(context.personId()==null || context.organizations().stream().noneMatch(o->o.organizationId().equals(org) && o.allowedRecordTypes().contains(type))) throw GrowthProblems.forbidden();
        return context.personId();
    }
    @Override @Transactional(propagation=Propagation.MANDATORY)
    public void guard(long actor) {
        try {authorization.begin(PersonAuthorityGate.Access.SHARED,actor);}
        catch(DataAccessException failure) {throw GrowthProblems.source(SourceFailure.AUTHORITY_GUARD, failure);}
    }
}
