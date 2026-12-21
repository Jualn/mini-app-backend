package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Page;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.roster.RosterImportBatch;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.CreationRecovery;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;
import cn.jualn.miniapp.module.person.model.roster.RosterImportResults;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.HeaderColumns;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.WorkbookSheets;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import java.util.ArrayList;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.*;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.decode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.instant;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.key;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.unavailable;

/** RosterImportBatch recovery, listed history and authorised workbook metadata. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PartyRosterImportQueries {
    private final QualificationMapper mapper;
    private final PersonMapper facts;
    private final PersonFactReaders readers;
    private final RosterAccess access;
    private final PartyRosterImports imports;
    private final RosterWorkbook excel;

    public Resource<RosterImportBatch> getImport(long actor, String id) {
        var c = readers.open(Access.EXCLUSIVE, actor);
        var row = imports.owned(actor, id, false, c.evaluatedAt());
        imports.restoreMissingPlan(actor, row, c);
        return resource(RosterImportSnapshot.project(row, c.evaluatedAt()), row.getRevision(), 200, null);
    }

    public Page<RosterImportBatch> imports(long actor, int page, int size, String state) {
        page(page, size);
        if (state != null && !Set.of("UPLOADED", "PREVIEW_READY", "COMMITTED", "EXPIRED").contains(state))
            throw invalid("state");
        var c = readers.open(Access.EXCLUSIVE, actor);
        access.capabilities(actor, false, c.evaluatedAt());
        var allowed = new ArrayList<RosterImportBatch>();
        for (var row : mapper.imports(actor)) {
            if (!access.organization(actor, row.getOrganizationId(), false, c.evaluatedAt())) continue;
            if (mapper.importCorruption(row.getId()) != 0) throw unavailable();
            if (state == null || state.equals(row.getState())) imports.restoreMissingPlan(actor, row, c);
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
        var result = decode(receipt.getResultJson(), RosterImportBatch.class);
        if (!organization.equals(result.organizationId())) throw unavailable();
        return new CreationRecovery("SUCCEEDED", result.importId());
    }

    public RosterImportResults results(long actor, String id, int page, int size) {
        page(page, size);
        var context = readers.open(actor);
        var at = context.evaluatedAt();
        access.capabilities(actor, false, at);
        var batch = mapper.rosterImport(id);
        if (batch == null || !access.organization(actor, batch.getOrganizationId(), false, at)
                || !"COMMITTED".equals(batch.getState())) throw problem(HttpStatus.NOT_FOUND, "not-found");
        var stored = mapper.importResult(id);
        if (stored == null) throw problem(HttpStatus.NOT_FOUND, "not-found");
        var results = decode(stored, RosterImportResults.class);
        var slice = paginate(results.items(), page, size, at);
        return new RosterImportResults(slice.items(), page, size, results.totalItems(), results.totals(), results.rosterConclusion());
    }

    public Page<RosterImportModels.DraftImport> draftImports(long actor, String organization, int page, int size) {
        page(page, size);
        var at = readers.open(actor).evaluatedAt();
        access.requireOrganization(actor, organization, false, at);
        // List metadata only. Opening the chosen import rechecks ownership, file
        // availability and the recoverable plan; listing must not repair plans.
        if (mapper.draftImportCorruption(actor, organization, at) != 0) throw unavailable();
        long count = mapper.draftImportCount(actor, organization, at);
        var rows = mapper.draftImports(actor, organization, at, size, (long) (page - 1) * size).stream()
                .map(row -> new RosterImportModels.DraftImport(row.importId(), row.sourceReference(),
                        row.state(), instant(row.expiresAt()))).toList();
        return new Page<>(rows, page, size, count, instant(at));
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
        var c=readers.open(actor);var row=imports.owned(actor,id,false,c.evaluatedAt());
        var bytes=imports.workbook(row,c.evaluatedAt());
        var view=new WorkbookSheets(id,Long.toString(row.getRevision()),sourceRead(()->excel.sheets(bytes)));
        return resource(view,row.getRevision(),200,null);
    }

    public Resource<HeaderColumns> columns(long actor,String id,int sheet,int header) {
        var c=readers.open(actor);var row=imports.owned(actor,id,false,c.evaluatedAt());
        var bytes=imports.workbook(row,c.evaluatedAt());
        var view=new HeaderColumns(id,Long.toString(row.getRevision()),sheet,header,sourceRead(()->excel.headers(bytes,sheet,header)));
        return resource(view,row.getRevision(),200,null);
    }

    static <T> T sourceRead(java.util.function.Supplier<T> read) {
        try {return read.get();}
        catch(cn.jualn.miniapp.common.exception.ContractProblemException failure) {
            if(failure.getStatus()==HttpStatus.UNPROCESSABLE_ENTITY) throw unavailable();
            throw failure;
        }
    }

}
