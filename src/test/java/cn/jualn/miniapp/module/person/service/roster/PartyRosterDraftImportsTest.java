package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartyRosterDraftImportsTest {
    private final QualificationMapper mapper = mock(QualificationMapper.class);
    private final PersonFactReaders readers = mock(PersonFactReaders.class);
    private final RosterAccess access = mock(RosterAccess.class);
    private final PartyRosterImports imports = mock(PartyRosterImports.class);
    private final RosterWorkbook workbook = mock(RosterWorkbook.class);
    private final PartyRosterImportQueries queries = new PartyRosterImportQueries(
            mapper, mock(PersonMapper.class), readers, access, imports, workbook);
    private final LocalDateTime at = LocalDateTime.of(2026, 12, 21, 12, 0);

    PartyRosterDraftImportsTest() {
        var context = mock(PersonReadContext.class);
        when(context.evaluatedAt()).thenReturn(at);
        when(readers.open(7L)).thenReturn(context);
    }

    @Test
    void listsOnlyRequestedPageUsingOneScopeAndTimeWithoutRecoveringFilesOrPlans() {
        when(mapper.draftImportCount(7L, "org", at)).thenReturn(11L);
        when(mapper.draftImports(7L, "org", at, 10, 10L)).thenReturn(List.of(
                new QualificationMapper.DraftImport("draft", "名单", "PREVIEW_READY", at.plusHours(1))));
        var result = queries.draftImports(7L, "org", 2, 10);
        assertEquals(11L, result.totalItems());
        assertEquals(2, result.page());
        assertEquals(10, result.pageSize());
        assertEquals("draft", result.items().get(0).importId());
        var order = inOrder(access, mapper);
        order.verify(access).requireOrganization(7L, "org", false, at);
        order.verify(mapper).draftImportCorruption(7L, "org", at);
        order.verify(mapper).draftImportCount(7L, "org", at);
        order.verify(mapper).draftImports(7L, "org", at, 10, 10L);
        verifyNoMoreInteractions(mapper);
        verifyNoInteractions(imports, workbook);
    }

    @Test
    void corruptSourceDoesNotReturnEmptyPage() {
        when(mapper.draftImportCorruption(7L, "org", at)).thenReturn(1L);
        assertThrows(ContractProblemException.class, () -> queries.draftImports(7L, "org", 1, 10));
        verify(mapper, never()).draftImportCount(anyLong(), anyString(), any());
        verifyNoInteractions(imports, workbook);
    }

    @Test
    void deniedScopeNeverQueriesDraftData() {
        doThrow(new IllegalStateException("denied")).when(access).requireOrganization(7L, "other", false, at);
        assertThrows(IllegalStateException.class, () -> queries.draftImports(7L, "other", 1, 10));
        verifyNoInteractions(mapper, imports, workbook);
    }
}
