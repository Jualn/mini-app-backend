package cn.jualn.miniapp.module.authorization.service.governance;

import cn.jualn.miniapp.module.authorization.service.governance.DutyOptions.Option;
import cn.jualn.miniapp.module.authorization.service.governance.DutyRecipientPage.RecipientOption;
import cn.jualn.miniapp.module.authorization.service.governance.DutyRecipientPage.RecipientOrganization;
import cn.jualn.miniapp.module.authorization.service.governance.DutyRecipientPage.RecipientPerson;
import cn.jualn.miniapp.module.authorization.service.governance.DutyTargetPage.TargetOption;
import cn.jualn.miniapp.module.authorization.service.governance.EffectiveDuties.EffectiveDuty;

import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;

import cn.jualn.miniapp.module.authorization.service.governance.UnifiedGovernancePolicy.Context;

import cn.jualn.miniapp.module.authorization.model.DutyOperations;

import static cn.jualn.miniapp.module.authorization.support.UnifiedProblems.*;

import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Isolation;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;

import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.AuthorityPage;
import cn.jualn.miniapp.module.authorization.mapper.AuthorityRow;
import cn.jualn.miniapp.module.authorization.mapper.CursorRow;

/** Candidate and effective-duty reads with snapshot-bound persistent continuation. */
@Service
@Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class UnifiedAuthorizationQueries {
    private final UnifiedMapper mapper;
    private final RbacMapper rbac;
    private final RbacCatalog catalog;
    private final UnifiedDutyCatalog duties;
    private final UnifiedDutyReader reader;
    private final PersonBusinessScopes persons;
    private final cn.jualn.miniapp.module.person.service.access.DutyCandidateDirectory candidates;
    private final UnifiedGovernancePolicy policy;
    private final UnifiedDutyViews views;

    public UnifiedAuthorizationQueries(UnifiedMapper mapper, RbacMapper rbac, TransactionalAuthorization locks,
            RbacCatalog catalog, UnifiedDutyCatalog duties, UnifiedDutyReader reader, PersonBusinessScopes persons,
            cn.jualn.miniapp.module.person.service.access.DutyCandidateDirectory candidates) {
        this.mapper = mapper;
        this.rbac = rbac;
        this.catalog = catalog;
        this.duties = duties;
        this.reader = reader;
        this.persons = persons;
        this.candidates = candidates;
        this.policy = new UnifiedGovernancePolicy(mapper, rbac, locks, duties, reader, persons);
        this.views = new UnifiedDutyViews(mapper, reader);
    }

    static final String NO_DUTY_DEADLINE = "9999-12-31T23:59:59Z";

    public DutyOptions options(long actor, int size, String cursor) {
        var c = policy.open(actor, false);
        var options = new ArrayList<Option>();
        var root = policy.root(c.actor());
        if (root != null) {
            for (var t : duties.templates())
                if (policy.ready(t.dutyCode())) {
                    List<Target> targets = new ArrayList<>();
                    if(t.targetTypes().contains("PLATFORM"))targets.add(new Target("PLATFORM",null,null));
                    if(t.targetTypes().contains("ORGANIZATION"))targets.addAll(persons.organizations().stream()
                            .filter(id -> !(t.dutyCode().startsWith("PARTY_PERSONNEL_") || "PARTY_ORG_PERSONNEL_MANAGE".equals(t.dutyCode())) || persons.isActivePartyOrganization(id))
                            .map(id->new Target("ORGANIZATION",null,id)).toList());
                    if (!targets.isEmpty())
                        options.add(new Option(t.dutyCode(), t.roleCode(), t.namespace(), catalog.rolePermissions(t.roleCode(), t.namespace()), targets,
                                NO_DUTY_DEADLINE, root.assignmentId(), null));
                }
        } else for (var a : mapper.authorities())
            if (a.getGranteeUserId() == actor && "ACTIVE".equals(reader.authorityStatus(a, c.at()))) {
                for (var s : reader.list(a.getCeilings(), Selection.class))
                    if (policy.ready(s.dutyCode())) {
                        var t = duties.template(s.dutyCode());
                        options.add(new Option(t.dutyCode(), t.roleCode(), t.namespace(), catalog.rolePermissions(t.roleCode(), t.namespace()),
                                List.of(s.target()), s.expiresAt(), a.getId(), s.audienceTargets()));
                    }
            }
        options.sort(Comparator.comparing(Option::dutyCode).thenComparing(Option::authorityId).thenComparing(reader::encode));
        var p = views.page(actor, "options", options, size, cursor, c.at(), c.actor().catalogVersion());
        return new DutyOptions(RbacTime.wire(c.at()), c.actor().catalogVersion(), root != null, p.items(), p.next());
    }

    record CandidateSource(Context context, AuthorityRow authority, List<Selection> ceilings) {}

    CandidateSource candidateSource(long actor, String authority, String duty) {
        var c=policy.open(actor,false);
        duties.template(duty);
        if (!policy.ready(duty)) throw unavailable();
        var root=policy.root(c.actor());
        if (root!=null) {
            if (!root.assignmentId().equals(authority)) throw missing();
            return new CandidateSource(c,null,null);
        }
        var owned=mapper.authorities().stream().filter(a->a.getGranteeUserId()==actor
                && "ACTIVE".equals(reader.authorityStatus(a,c.at()))).toList();
        if(owned.isEmpty()) throw forbidden();
        var a=owned.stream().filter(x->x.getId().equals(authority)).findFirst().orElseThrow(cn.jualn.miniapp.module.authorization.support.UnifiedProblems::missing);
        var ceilings=reader.list(a.getCeilings(),Selection.class).stream().filter(x->duty.equals(x.dutyCode())).toList();
        if(ceilings.isEmpty()) throw missing();
        return new CandidateSource(c,a,ceilings);
    }

    public DutyTargetPage targetOptions(long actor,String authority,String duty,String type,String q,int size,String cursor) {
        candidateQuery(size,q);
        var source=candidateSource(actor,authority,duty);var c=source.context();var t=duties.template(duty);
        if(type!=null && !Set.of("PLATFORM","PERSON","ORGANIZATION").contains(type)) throw RbacProblems.invalidQuery("targetType");
        var types=t.targetTypes().stream().filter(x->type==null||type.equals(x)).sorted().toList();
        if(types.isEmpty()) throw RbacProblems.invalidQuery("targetType");
        var ceilings=source.ceilings()==null?null:source.ceilings().stream().map(x->new cn.jualn.miniapp.module.person.service.access.DutyCandidateDirectory.Ceiling(x.target().type(),x.target().personId(),x.target().organizationId())).toList();
        if(source.ceilings()!=null && !DutyOperations.growth(duty) && source.ceilings().stream().anyMatch(x->"PLATFORM".equals(x.target().type())))ceilings=null;
        String binding=candidateBinding(source,List.of("targets",authority,duty,type==null?"":type,q==null?"":q,size));
        long offset=candidateOffset(actor,binding,cursor,c.at());
        var rows=candidates.targets(ceilings,types,Set.of("POINTS_CORRECTION", "POINTS_GRANT_CORRECT", "POINTS_GRANT_REVOKE", "POINTS_LEDGER_READ", "POINTS_APPLICATION_READ").contains(duty),(duty.startsWith("PARTY_PERSONNEL_") || "PARTY_ORG_PERSONNEL_MANAGE".equals(duty)),"MENTOR".equals(t.namespace()),
                catalog.role(t.roleCode()).name()+" · 平台",q,offset,size+1);
        boolean more=rows.size()>size;if(more)rows=rows.subList(0,size);
        var items=rows.stream().map(x->new TargetOption(new Target(x.type(),x.personId(),x.organizationId()),
                "PLATFORM".equals(x.type())?catalog.role(t.roleCode()).name()+" · 平台":x.label(),x.distinguishingLabel())).toList();
        return new DutyTargetPage(RbacTime.wire(c.at()),c.actor().catalogVersion(),c.actor().authorizationVersion(),items,
                more?candidateNext(actor,binding,offset+size,source):null);
    }

    public DutyRecipientPage recipientOptions(long actor,String authority,String duty,Target target,String filter,String q,int size,String cursor) {
        candidateQuery(size,q);
        if(target==null || !Set.of("PLATFORM","PERSON","ORGANIZATION").contains(target.type())
                || ("PERSON".equals(target.type()) != (target.personId()!=null))
                || ("ORGANIZATION".equals(target.type()) != (target.organizationId()!=null))) throw RbacProblems.invalidQuery("targetType");
        var source=candidateSource(actor,authority,duty);var c=source.context();
        String until=source.authority()==null?"9999-12-31T23:59:59Z":RbacTime.wire(source.authority().getExpiresAt());
        var selection=new Selection(duty,target,until,null);
        if(!duties.template(duty).targetTypes().contains(target.type())) throw RbacProblems.invalidQuery("targetType");
        if(source.ceilings()!=null && source.ceilings().stream().noneMatch(x->DutyOperations.growth(duty)?x.target().equals(target):policy.targetCovers(x.target(),target))) throw missing();
        policy.selection(selection,c.at(),false);
        boolean independent=source.authority()==null || "INDEPENDENT_APPROVAL".equals(source.authority().getRecipientRule());
        if(!independent && !"ORGANIZATION".equals(target.type())) throw missing();
        // A name/filter lookup must remain in the approved visible target set.
        if(filter!=null) {
            if(!"PLATFORM".equals(target.type()) && !("ORGANIZATION".equals(target.type()) && filter.equals(target.organizationId()))) throw missing();
            persons.requireOrganization(filter);
        }
        String binding=candidateBinding(source,java.util.Arrays.asList("recipients",authority,duty,target,filter,q,size));
        long offset=candidateOffset(actor,binding,cursor,c.at());
        var rows=candidates.recipients(independent,target.organizationId(),filter,q,c.at(),offset,size+1);
        boolean more=rows.size()>size;if(more)rows=rows.subList(0,size);
        List<String> visible=filter!=null?List.of(filter):"ORGANIZATION".equals(target.type())?List.of(target.organizationId()):null;
        var organizations=candidates.organizations(rows.stream().map(x->x.personId()).filter(Objects::nonNull).distinct().toList(),visible,c.at());
        var accountIds=rows.stream().map(x->x.userId()).filter(Objects::nonNull).distinct().toList();
        var accounts=accountIds.isEmpty()?java.util.Map.<Long,RbacModels.Subject>of():rbac.subjects(accountIds).stream()
                .collect(java.util.stream.Collectors.toMap(RbacModels.Subject::getUserId,java.util.function.Function.identity()));
        if(accounts.size()!=accountIds.size() || accounts.values().stream().anyMatch(a->!"ASSIGNMENT".equals(a.getSource()) || a.getVersion()==null || a.getVersion().isBlank()))throw unavailable();
        var items=new ArrayList<RecipientOption>();
        for(var row:rows) {
            var person=row.personId()==null?null:new RecipientPerson(row.personId(),row.realName(),organizations.stream()
                    .filter(o->row.personId().equals(o.personId())).limit(20)
                    .map(o->new RecipientOrganization(o.organizationId(),o.name(),o.distinguishingLabel())).toList());
            String state=row.userId()==null?"PERSON_UNBOUND":person==null?"ACCOUNT_ONLY":"BOUND";
            String reason=row.userId()==null?"PERSON_UNBOUND":!RbacAuthorizationReader.accountEligible(accounts.get(row.userId()),c.at())?"ACCOUNT_BLOCKED":row.userId()==actor
                    || row.personId()!=null && !"ACTIVE".equals(row.personStatus())?"RECIPIENT_INELIGIBLE":"NONE";
            items.add(new RecipientOption(row.candidateId(),state,row.userId()==null?null:row.userId().toString(),row.nickname(),person,"NONE".equals(reason),reason));
        }
        return new DutyRecipientPage(RbacTime.wire(c.at()),c.actor().catalogVersion(),c.actor().authorizationVersion(),items,
                more?candidateNext(actor,binding,offset+size,source):null);
    }

    static void candidateQuery(int size,String q) {
        if(size<1 || size>50) throw RbacProblems.invalidQuery("pageSize");
        if(q!=null && (q.isBlank() || q.length()>100)) throw RbacProblems.invalidQuery("q");
    }
    String candidateBinding(CandidateSource s,Object request) {
        return UnifiedCommandReceipts.fingerprint(reader, java.util.Arrays.asList(request,s.context().epoch(),s.context().actor().authorizationVersion(),
                s.context().actor().catalogVersion(),s.authority(),s.ceilings(),rbac.candidateDirectoryVersion()));
    }
    long candidateOffset(long actor,String binding,String cursor,LocalDateTime at) {
        if(cursor==null)return 0;
        var value=mapper.cursor(cursor);
        if(value==null || value.actor()!=actor || !binding.equals(value.binding()) || !value.expiresAt().isAfter(at))
            throw problem(HttpStatus.BAD_REQUEST,"invalid-cursor");
        return value.itemOffset();
    }
    String candidateNext(long actor,String binding,long offset,CandidateSource source) {
        var c=source.context();var until=c.at().plusMinutes(5);var boundary=candidates.nextBoundary(c.at());
        if(boundary!=null && boundary.isBefore(until))until=boundary;
        if(source.authority()!=null && source.authority().getExpiresAt().isBefore(until))until=source.authority().getExpiresAt();
        String id=id();one(mapper.insertCursor(new CursorRow(id,actor,binding,offset,until)));return id;
    }

    public EffectiveDuties effective(long actor, long user, int size, String cursor) {
        var c = policy.open(actor, false);
        var rows = persons.forUser(user);
        if (actor != user && policy.root(c.actor()) == null)
            rows = rows.stream().filter(s -> policy.canGovern(actor, s, c.at())).toList();
        if (actor != user && policy.root(c.actor()) == null && rows.isEmpty()) throw missing();
        var target = policy.target(user);
        var items = rows.stream().map(s -> views.effective(s, c.at())).sorted(Comparator.comparing(EffectiveDuty::dutyCode).thenComparing(e -> e.source().scopeGrantIds().get(0))).toList();
        var p = views.page(actor, "effective:" + user, items, size, cursor, c.at(), c.actor().catalogVersion() + target.getVersion());
        return new EffectiveDuties(Long.toString(user), target.getVersion(), c.actor().catalogVersion(), RbacTime.wire(c.at()), p.items(), p.next());
    }

    public AuthorityPage authorities(long actor, int size, String cursor) {
        var c = policy.open(actor, false);
        boolean root = policy.root(c.actor()) != null;
        var items = mapper.authorities().stream().filter(a -> root || a.getGranteeUserId() == actor || a.getGrantedBy() == actor)
                .map(a -> views.authority(a, c.at())).toList();
        var p = views.page(actor, "authorities", items, size, cursor, c.at(), c.actor().catalogVersion());
        return new AuthorityPage(p.items(), p.next());
    }

    private static void one(int count) { if (count != 1) throw unavailable(); }
    private static String id() { return UUID.randomUUID().toString(); }
}
