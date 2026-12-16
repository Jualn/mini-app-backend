package cn.jualn.miniapp.module.person.service.roster;

import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.*;

import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Column;
import cn.jualn.miniapp.module.person.model.roster.RosterImportBatch;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Mapping;

import cn.jualn.miniapp.module.person.entity.QualificationRows;

import com.fasterxml.jackson.core.type.TypeReference;

import java.time.LocalDateTime;

import java.util.List;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.tree;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.conflict;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.decode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.instant;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.unavailable;

/** Frozen import representation shared by recovery and the event journal. */
final class RosterImportSnapshot {
    private RosterImportSnapshot() {}

    static RosterImportBatch project(QualificationRows.Import row, LocalDateTime at) {
        if(!currentMapping(row)) throw conflict();
        String state = !"COMMITTED".equals(row.getState()) && !row.getExpiresAt().isAfter(at)
                ? "EXPIRED" : row.getState();
        boolean preview = "PREVIEW_READY".equals(state);
        return new RosterImportBatch(row.getId(), row.getOrganizationId(), row.getSourceReference(), state,
                decode(row.getColumnsJson(), new TypeReference<List<Column>>() {
                }), Long.toString(row.getRevision()), instant(row.getExpiresAt()), row.getRowCount(), row.getInvalidRowCount(), row.getImportedCount(),
                row.getMappingJson() == null ? null : decode(row.getMappingJson(), Mapping.class),row.getNamespace(),
                row.getWorkbook()==null || !row.getFileRetainUntil().isAfter(at)?"PURGED":"AVAILABLE",instant(row.getFileRetainUntil()),
                preview ? row.getPlanId() : null, preview ? instant(row.getPlanExpiresAt()) : null);
    }

    static boolean currentMapping(QualificationRows.Import row) {
        if(row.getMappingJson()==null) return true;
        try {return tree(row.getMappingJson()).path("columns").has("majorClass");}
        catch(Exception e) {throw unavailable();}
    }

}
