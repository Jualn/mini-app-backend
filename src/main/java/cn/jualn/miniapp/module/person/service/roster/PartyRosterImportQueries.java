package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;


import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.*;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;

import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.CreationRecovery;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.HeaderColumns;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.Import;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Page;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.WorkbookSheets;

import cn.jualn.miniapp.module.person.entity.QualificationRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;

import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.http.HttpStatus;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.decode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.instant;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.key;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.unavailable;

/** Import recovery, listed history and authorised workbook metadata. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PartyRosterImportQueries {
    private final QualificationMapper mapper;
    private final PersonMapper facts;
    private final PersonFactReaders readers;
    private final RosterAccess access;
    private final PersonPrivateData secrets;
    private final RosterWorkbook excel;

    public Resource<Import> getImport(long actor, String id) {
        var c = readers.open(Access.EXCLUSIVE, actor);
        var row = owned(actor, id, false, c.evaluatedAt());
        restoreMissingPlan(actor, row, c);
        return resource(RosterImportSnapshot.project(row, c.evaluatedAt()), row.getRevision(), 200, null);
    }

    public Page<Import> imports(long actor, int page, int size, String state) {
        page(page, size);
        if (state != null && !Set.of("UPLOADED", "PREVIEW_READY", "COMMITTED", "EXPIRED").contains(state))
            throw invalid("state");
        var c = readers.open(Access.EXCLUSIVE, actor);
        access.capabilities(actor, false, c.evaluatedAt());
        var allowed = new ArrayList<Import>();
        for (var row : mapper.imports(actor)) {
            if (!access.organization(actor, row.getOrganizationId(), false, c.evaluatedAt())) continue;
            if (mapper.importCorruption(row.getId()) != 0) throw unavailable();
            if (state == null || state.equals(row.getState())) restoreMissingPlan(actor, row, c);
            var view = RosterImportSnapshot.project(row, c.evaluatedAt());
            if (state == null || state.equals(view.state())) allowed.add(view);
        }
        return paginate(allowed, page, size, c.evaluatedAt());
    }

    public CreationRecovery creationReceipt(long actor, String organization, String key) {
        key(key);
        var c = readers.open(actor);
        access.requireOrganization(actor, organization, false, c.evaluatedAt());
        var receipt = facts.receipt(actor, "createPartyRosterImport", organization, key);
        if (receipt == null) return new CreationRecovery("NOT_FOUND", null);
        if (receipt.getStatus() == 202) return new CreationRecovery("IN_PROGRESS", null);
        if (receipt.getStatus() != 201 || facts.event(receipt.getEventId()) == null) throw unavailable();
        var result = decode(receipt.getResultJson(), Import.class);
        if (!organization.equals(result.organizationId())) throw unavailable();
        return new CreationRecovery("SUCCEEDED", result.importId());
    }

    public RosterImportModels.ImportResults results(long actor, String id, int page, int size) {
        page(page, size);
        var context = readers.open(actor);
        var at = context.evaluatedAt();
        access.capabilities(actor, false, at);
        var batch = mapper.rosterImport(id);
        if (batch == null || !access.organization(actor, batch.getOrganizationId(), false, at)
                || !"COMMITTED".equals(batch.getState())) throw problem(HttpStatus.NOT_FOUND, "not-found");
        var stored = mapper.importResult(id);
        if (stored == null) throw problem(HttpStatus.NOT_FOUND, "not-found");
        var results = decode(stored, RosterImportModels.ImportResults.class);
        var slice = paginate(results.items(), page, size, at);
        return new RosterImportModels.ImportResults(slice.items(), page, size, results.totalItems(), results.totals(), results.rosterConclusion());
    }

    public Page<RosterImportModels.OrganizationImport> organizationImports(long actor, String organization, int page, int size) {
        page(page, size);
        var at = readers.open(actor).evaluatedAt();
        access.requireOrganization(actor, organization, false, at);
        long count = mapper.committedImportCount(organization);
        var rows = mapper.committedImports(organization, size, (long) (page - 1) * size).stream()
                .map(row -> new RosterImportModels.OrganizationImport(row.importId(), row.sourceReference(),
                        instant(row.committedAt()), row.importedCount())).toList();
        return new Page<>(rows, page, size, count, instant(at));
    }

    public Resource<WorkbookSheets> sheets(long actor,String id) {
        var c=readers.open(actor);var row=owned(actor,id,false,c.evaluatedAt());
        var bytes=workbook(row,c.evaluatedAt());
        var view=new WorkbookSheets(id,Long.toString(row.getRevision()),sourceRead(()->excel.sheets(bytes)));
        return resource(view,row.getRevision(),200,null);
    }

    public Resource<HeaderColumns> columns(long actor,String id,int sheet,int header) {
        var c=readers.open(actor);var row=owned(actor,id,false,c.evaluatedAt());
        var bytes=workbook(row,c.evaluatedAt());
        var view=new HeaderColumns(id,Long.toString(row.getRevision()),sheet,header,sourceRead(()->excel.headers(bytes,sheet,header)));
        return resource(view,row.getRevision(),200,null);
    }

    QualificationRows.Import owned(long actor, String id, boolean write, LocalDateTime at) {
        access.capabilities(actor, write, at);
        var row = mapper.rosterImport(id);
        if (row == null || row.getCreator() != actor || !access.organization(actor, row.getOrganizationId(), write, at))
            throw problem(HttpStatus.NOT_FOUND, "not-found");
        if (mapper.importCorruption(id) != 0) throw unavailable();
        if(write) access.requireImport(actor,row.getOrganizationId(),at);
        return row;
    }

    byte[] workbook(QualificationRows.Import row,LocalDateTime at) {
        if(row.getWorkbook()==null || !row.getFileRetainUntil().isAfter(at))
            throw problem(HttpStatus.GONE,"roster-file-unavailable");
        return secrets.decrypt("workbook",row.getWorkbook());
    }

    static <T> T sourceRead(java.util.function.Supplier<T> read) {
        try {return read.get();}
        catch(cn.jualn.miniapp.common.exception.ContractProblemException failure) {
            if(failure.getStatus()==HttpStatus.UNPROCESSABLE_ENTITY) throw unavailable();
            throw failure;
        }
    }

}
