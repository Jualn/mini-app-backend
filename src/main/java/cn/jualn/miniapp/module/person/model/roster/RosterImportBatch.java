package cn.jualn.miniapp.module.person.model.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Column;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Mapping;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Shared import status and historical receipt shape. Replay updates file availability, not historical decisions. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RosterImportBatch(String importId, String organizationId, String sourceReference, String state,
                                List<Column> columns, String version, Instant expiresAt, Integer rowCount,
                                Integer invalidRowCount, Integer importedCount, Mapping mapping, String namespace,
                                String fileStatus, Instant fileRetainUntil, String planId, Instant planExpiresAt) {}
