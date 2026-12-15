package cn.jualn.miniapp.module.person.service.roster;

import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.*;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.facts.PersonProjection;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonAccess;
import cn.jualn.miniapp.module.person.service.support.PersonnelJournal;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;

import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.person.bo.PersonBO;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Audit;
import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels.Correction;
import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels.Entry;
import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels.EntryQuery;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Page;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.PrivateValues;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;

import cn.jualn.miniapp.module.person.entity.QualificationRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.conflict;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.decode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.encode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.instant;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.key;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.mask;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.match;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.one;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.reason;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.text;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.unavailable;

/** Source entry evidence, scoped queries and correction history. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PartyRosterEntries {
    private final QualificationMapper mapper;
    private final PersonMapper facts;
    private final PersonFactReaders readers;
    private final RosterAccess access;
    private final PersonPrivateData secrets;
    private final PersonnelJournal journal;
    private final PersonCatalog catalog;
    private final ManagedPersonMapper managed;
    private final ManagedPersonIdentifierService identifiers;
    private final ManagedPersonAccess personAccess;

    public Page<Entry> entries(long actor, int page, int size, EntryQuery query) {
        page(page, size);
        validateQuery(query);
        var c = readers.open(actor);
        access.capabilities(actor, false, c.evaluatedAt());
        if (query.organizationId() != null)
            access.requireOrganization(actor, query.organizationId(), false, c.evaluatedAt());
        var authorized = new ArrayList<Entry>();
        long total = 0, start = (long) (page - 1) * size;
        var organizations = new HashMap<String, Boolean>();
        for (String after = null; ; ) {
            var batch = mapper.entriesAfter(after, 256);
            if (batch.isEmpty()) break;
            for (var row : batch) {
                if (query.organizationId() != null && !query.organizationId().equals(row.getOrganizationId())) continue;
                if (!organizations.computeIfAbsent(row.getOrganizationId(), org -> access.organization(actor, org, false, c.evaluatedAt()))
                        || !access.personWithinOrganization(actor, row, false, c.evaluatedAt())) continue;
                var value = readProjection(actor,row,c);
                if (query.organizationId() != null && !query.organizationId().equals(value.organizationId())
                        || query.linkState() != null && !query.linkState().equals("BOUND".equals(value.accountBindingState())?"LINKED":"UNBOUND".equals(value.accountBindingState())?"UNLINKED":null)
                        || query.stageId() != null && !query.stageId().equals(value.personIdentity() == null ? value.expectedStageId() : value.personIdentity().currentRecord() == null ? null : value.personIdentity().currentRecord().stageId())
                        || query.baselineStatus() != null && !query.baselineStatus().equals(value.baselineStatus())
                        || query.q() != null && !value.realName().contains(query.q().strip())
                        || query.identityVerification() != null && (value.personIdentity() == null || !query.identityVerification().equals(value.personIdentity().verification().name())))
                    continue;
                if (total >= start && authorized.size() < size) authorized.add(value);
                total++;
            }
            after = batch.get(batch.size() - 1).getId();
        }
        return new Page<>(List.copyOf(authorized), page, size, total, instant(c.evaluatedAt()));
    }

    public Resource<Entry> entry(long actor, String id) {
        var c = readers.open(actor);
        access.capabilities(actor, false, c.evaluatedAt());
        var row = entryRow(id);
        if (!access.entry(actor, row, false, c.evaluatedAt())) throw problem(HttpStatus.NOT_FOUND, "not-found");
        return resource(readProjection(actor,row,c), row.getRevision(), 200, null);
    }

    public Resource<Entry> correct(long actor, String id, Correction input, String key, String match) {
        var command = normalize(input);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        access.capabilities(actor, true, c.evaluatedAt());
        var row = entryRow(id);
        access.requireOperation(actor,row.getOrganizationId(),"MAINTAIN_PROFILE",c.evaluatedAt());
        if (!access.entry(actor, row, true, c.evaluatedAt())) throw problem(HttpStatus.NOT_FOUND, "not-found");
        var replay = journal.replay(actor, "correctPartyRosterEntry", id, key, command, Entry.class);
        if (replay != null) return replay;
        match(match, row.getRevision());
        var before = project(row, c.evaluatedAt());
        var old = values(row);
        if (!row.getPersonId().equals(identifiers.rosterPerson(command.studentNumber()))) throw conflict();
        var digest = digest(command.studentNumber());
        if ("ACTIVE".equals(command.baselineStatus()) && mapper.byStudent(digest).stream().anyMatch(e -> row.getOrganizationId().equals(e.getOrganizationId()) && !id.equals(e.getId())))
            throw conflict();
        row.setStudentDigest(digest);
        row.setPrivateValues(encrypt("entry", new PrivateValues(command.realName(), command.studentNumber(), command.majorClass())));
        row.setExpectedStageId(command.expectedStageId());
        row.setBaselineStatus(command.baselineStatus());
        row.setRevision(row.getRevision() + 1);
        row.setLastEventId(id());
        var result = journal.append(actor, "correctPartyRosterEntry", id, key, command, row.getLastEventId(), "ROSTER_ENTRY", row.getRevision(), before, project(row, c.evaluatedAt()),
                command.reason(), command.verificationReference(), "ADMIN_VERIFIED_SOURCE", row.getSourceReference(), row.getRevision(), actor, c.evaluatedAt(), 200, null);
        one(mapper.saveEntry(row));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                access.requireOperation(actor,row.getOrganizationId(),"MAINTAIN_PROFILE",facts.now());
                if (!access.entry(actor, row, true, facts.now())) throw problem(HttpStatus.NOT_FOUND, "not-found");
            }
        });
        return result;
    }

    public Page<Audit> history(long actor, String id, int page, int size) {
        page(page, size);
        var c = readers.open(actor);
        access.capabilities(actor, false, c.evaluatedAt());
        var row = entryRow(id);
        if (!access.entry(actor, row, false, c.evaluatedAt())) throw problem(HttpStatus.NOT_FOUND, "not-found");
        return historyPage(mapper, "ROSTER_ENTRY", id, page, size, c.evaluatedAt());
    }

    private Entry readProjection(long actor,QualificationRows.Entry row,PersonReadContext context) {
        var source=project(row,context.evaluatedAt());
        cn.jualn.miniapp.module.person.bo.PersonBO.Identity identity=null;String bindingState=null;
        if(personAccess.optionalRead(actor,row.getPersonId(),context.evaluatedAt())) {
            readers.identity(row.getPersonId(),context);identity=PersonProjection.identity(row.getPersonId(),facts.head(row.getPersonId()));
            var binding=managed.personBinding(row.getPersonId());
            if(binding==null || personAccess.optionalAccountRead(actor,binding.getUserId(),context.evaluatedAt())) bindingState=binding==null?"UNBOUND":"BOUND";
        }
        return new Entry(source.rosterEntryId(),source.organizationId(),source.realName(),source.studentNumberMasked(),source.majorClass(),source.expectedStageId(),source.baselineStatus(),source.sourceReference(),source.version(),source.personId(),bindingState,identity);
    }

    private QualificationRows.Entry entryRow(String id) {
        var row = mapper.entry(id);
        if (row == null) throw problem(HttpStatus.NOT_FOUND, "not-found");
        return row;
    }

    PrivateValues values(QualificationRows.Entry row) {
        if (mapper.entryCorruption(row.getId()) != 0) throw unavailable();
        return payload(row);
    }

    private PrivateValues payload(QualificationRows.Entry row) {
        var value = decode(new String(secrets.decrypt("entry", row.getPrivateValues()), StandardCharsets.UTF_8), PrivateValues.class);
        if (!digest(value.studentNumber()).equals(row.getStudentDigest())) throw unavailable();
        return value;
    }

    byte[] encrypt(String purpose, Object value) {
        return secrets.encrypt(purpose, encode(value).getBytes(StandardCharsets.UTF_8));
    }

    String digest(String number) {
        return secrets.digest("student-number", number.strip());
    }

    private Correction normalize(Correction c) {
        if (c == null) throw invalid("body");
        reason(c.reason(), c.verificationReference());
        text(c.studentNumber(),100,"studentNumber");
        if (!catalog.confirmed(c.expectedStageId()) || c.baselineStatus() == null || !Set.of("ACTIVE", "SUSPENDED").contains(c.baselineStatus()))
            throw invalid("baselineStatus");
        return new Correction(text(c.realName(), 100, "realName"), c.studentNumber(), c.majorClass()==null?null:text(c.majorClass(), 200, "majorClass"), c.expectedStageId(), c.baselineStatus(), c.reason(), c.verificationReference());
    }

    private void validateQuery(EntryQuery q) {
        if (q.q() != null) text(q.q(), 100, "q");
        if (q.stageId() != null && !catalog.confirmed(q.stageId())) throw invalid("stageId");
        if (q.linkState() != null && !Set.of("UNLINKED", "LINKED", "EXCEPTION").contains(q.linkState())
                || q.baselineStatus() != null && !Set.of("ACTIVE", "SUSPENDED").contains(q.baselineStatus())
                || q.identityVerification() != null && !Set.of("UNKNOWN", "VERIFIED", "DISPUTED").contains(q.identityVerification()))
            throw invalid("filter");
    }

    Entry project(QualificationRows.Entry row,LocalDateTime at) {
        var v=values(row);
        return new Entry(row.getId(),row.getOrganizationId(),v.realName(),mask(v.studentNumber()),v.majorClass(),row.getExpectedStageId(),row.getBaselineStatus(),
            row.getSourceReference(),Long.toString(row.getRevision()),row.getPersonId(),null,null);
    }

}
