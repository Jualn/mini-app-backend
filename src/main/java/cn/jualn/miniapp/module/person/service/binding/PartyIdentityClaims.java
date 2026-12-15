package cn.jualn.miniapp.module.person.service.binding;

import cn.jualn.miniapp.module.person.service.facts.PersonFactJournal;

import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.*;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonProjection;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.support.PersonnelJournal;

import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.person.api.PartyIdentityClaim;
import cn.jualn.miniapp.module.person.model.PartyIdentityApplication;
import cn.jualn.miniapp.module.person.model.PartyIdentityEvidence;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Page;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;

import cn.jualn.miniapp.module.person.entity.QualificationRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.http.HttpStatus;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.conflict;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.instant;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.key;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.match;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.one;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.text;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.unavailable;

/** Exact-match identity claims and current-account evidence, independent of workbook intake. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PartyIdentityClaims {
    private final QualificationMapper mapper;
    private final PersonMapper facts;
    private final PersonFactReaders readers;
    private final TransactionalAuthorization accounts;
    private final PersonnelJournal journal;
    private final PersonCatalog catalog;
    private final ManagedPersonMapper managed;
    private final ManagedPersonIdentifierService identifiers;
    private final ManagedPersonBindingService bindings;

    public PartyIdentityEvidence myIdentity(long user) {
        var c=readers.open(user);readableAccount(user);var binding=managed.accountBinding(user);var at=c.evaluatedAt();
        if (binding != null) cn.jualn.miniapp.module.person.service.binding.PersonBindingTrust.require(binding);
        if(binding==null) return new PartyIdentityEvidence(Long.toString(user),null,null,null,"UNBOUND",instant(at),null,null,null,null);
        var profile=managed.profile(binding.getPersonId());if(profile==null) throw unavailable();
        String person=binding.getPersonId();var h=facts.head(person);
        if(!"ACTIVE".equals(profile.getStatus())) return new PartyIdentityEvidence(Long.toString(user),null,null,null,"PERSON_UNAVAILABLE",instant(at),null,null,person,binding.getId());
        if(h==null || "UNKNOWN".equals(h.getIdentityVerification())) return new PartyIdentityEvidence(Long.toString(user),"UNKNOWN",null,null,"UNKNOWN",instant(at),null,null,person,binding.getId());
        if("DISPUTED".equals(h.getIdentityVerification())) return new PartyIdentityEvidence(Long.toString(user),"DISPUTED",null,null,"DISPUTED",instant(at),null,null,person,binding.getId());
        if(!"VERIFIED".equals(h.getIdentityVerification()) || h.getIdentityChangeId()==null || h.getIdentityVerifiedAt()==null) throw unavailable();
        var event=facts.event(h.getIdentityChangeId());if(event==null) throw unavailable();
        String method=event.getVerificationMethod()==null?"ADMIN_MANUAL":event.getVerificationMethod();
        var identity=PersonProjection.identity(person,h);String status;
        if("NONE".equals(identity.presence())) status="NONE";
        else {var r=identity.currentRecord();if(r==null || !catalog.confirmed(r.stageId()) || r.validFrom()==null) throw unavailable();status=r.status();
            if(r.validFrom().isAfter(at)) status="NOT_YET_VALID";
            else if("ACTIVE".equals(status) && r.validUntil()!=null && !r.validUntil().isAfter(at)) status="EXPIRED";}
        return new PartyIdentityEvidence(Long.toString(user),"VERIFIED",identity.presence(),identity.currentRecord(),status,instant(at),instant(h.getIdentityVerifiedAt()),method,person,binding.getId());
    }
    private void readableAccount(long user) {
        if (!accounts.currentNow(user).accountEligible()) throw problem(HttpStatus.FORBIDDEN, "forbidden");
    }

    public Resource<PartyIdentityApplication> apply(long user,PartyIdentityClaim input,String key) {
        if(input==null) throw invalid("body");
        PersonFactJournal.key(key);
        var command=new PartyIdentityClaim(text(input.realName(),100,"realName"),text(input.studentNumber(),100,"studentNumber"));
        var c=readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE,user);
        readableAccount(user);String target=Long.toString(user),op="createMyPartyIdentityApplication";
        var replay=journal.replay(user,op,target,key,command,PartyIdentityApplication.class);if(replay!=null) return replay;
        String person=matchRosterPerson(command);
        var accountBinding=managed.accountBinding(user);var personBinding=managed.personBinding(person);
        if(accountBinding!=null && !person.equals(accountBinding.getPersonId()) || personBinding!=null && personBinding.getUserId()!=user) throw conflict();
        if(accountBinding!=null) {
            if(personBinding==null || !accountBinding.getId().equals(personBinding.getId()) || !cn.jualn.miniapp.module.person.service.binding.PersonBindingTrust.trusted(accountBinding)) throw unavailable();
            var existing=mapper.applicationForBinding(accountBinding.getId());
            if(existing!=null) {
                var result=journal.append(user,op,target,key,command,id(),"PARTY_APPLICATION",mapper.applicationEventVersion(existing.getId())+1,null,project(existing),
                    "Existing current binding matched",existing.getId(),"ROSTER_EXACT_MATCH",existing.getId(),1L,user,c.evaluatedAt(),201,null);
                ManagedPersonService.recheckBeforeCommit(()->readableAccount(user));return result;
            }
        }
        String application=id();String bindingId=accountBinding==null?bindings.bindFromRoster(user,person,application,key,c).bindingId():accountBinding.getId();
        var row=new QualificationRows.Application();row.setId(application);row.setApplicant(user);row.setPersonId(person);
        row.setBindingId(bindingId);row.setSubmittedAt(c.evaluatedAt());row.setSourceVersion(1);row.setLastEventId(id());
        var result=journal.append(user,op,target,key,command,row.getLastEventId(),"PARTY_APPLICATION",1,null,project(row),
            "Exact verified identifier and profile name match",application,"ROSTER_EXACT_MATCH",application,1L,user,c.evaluatedAt(),201,null);
        one(mapper.insertApplication(row));one(facts.advanceEpoch(Long.parseLong(c.authorityVersion())));
        ManagedPersonService.recheckBeforeCommit(()->readableAccount(user));return result;
    }

    public Long invitedAccount(String invitedPerson, PartyIdentityClaim input) {
        var person = matchRosterPerson(new PartyIdentityClaim(text(input.realName(), 100, "realName"),
                text(input.studentNumber(), 100, "studentNumber")));
        if (!invitedPerson.equals(person)) throw conflict();
        var binding = managed.personBinding(person);
        if (binding == null) return null;
        var inverse = managed.accountBinding(binding.getUserId());
        if (inverse == null || !binding.getId().equals(inverse.getId())
                || !cn.jualn.miniapp.module.person.service.binding.PersonBindingTrust.trusted(binding)) throw conflict();
        return binding.getUserId();
    }

    public void requireInvitedAccount(String person, long userId) {
        readers.open(userId);
        var profile = managed.profile(person);
        var binding = managed.personBinding(person);
        var inverse = managed.accountBinding(userId);
        if (profile == null || !"ACTIVE".equals(profile.getStatus()) || binding == null || inverse == null
                || binding.getUserId() != userId || !binding.getId().equals(inverse.getId())
                || !cn.jualn.miniapp.module.person.service.binding.PersonBindingTrust.trusted(binding)) throw conflict();
    }

    private String matchRosterPerson(PartyIdentityClaim command) {
        String person;
        try { person = identifiers.rosterPerson(command.studentNumber()); }
        catch (cn.jualn.miniapp.common.exception.ContractProblemException failure) {
            if (failure.getStatus() != HttpStatus.CONFLICT) throw failure;
            throw conflict();
        }
        if (person == null) throw conflict();
        var profile = managed.profile(person);
        if (profile == null || !"ACTIVE".equals(profile.getStatus())
                || !command.realName().equals(profile.getRealName())) throw conflict();
        return person;
    }
    public Page<PartyIdentityApplication> applications(long user, int page, int size) {
        page(page, size);
        var c = readers.open(user);
        if (!accounts.currentNow(user).accountEligible()) throw conflict();
        return new Page<>(mapper.applications(user,size,(long)(page-1)*size).stream().map(PartyIdentityClaims::project).toList(),page,size,mapper.applicationCount(user),instant(c.evaluatedAt()));
    }

    private static PartyIdentityApplication project(QualificationRows.Application row) {
        return new PartyIdentityApplication(row.getId(), Long.toString(row.getApplicant()), "APPROVED", instant(row.getSubmittedAt()), "1", "ROSTER_EXACT_MATCH", instant(row.getSubmittedAt()),row.getPersonId(),row.getBindingId());
    }

}
