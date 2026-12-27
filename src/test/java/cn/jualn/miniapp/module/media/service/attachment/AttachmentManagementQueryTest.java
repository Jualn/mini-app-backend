package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.audit.service.history.AttachmentHistoryReader;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.service.target.AttachmentReferenceReader;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AttachmentManagementQueryTest {
    private final CurrentAuthorization authorization = mock(CurrentAuthorization.class);
    private final MediaAttachmentMapper mapper = mock(MediaAttachmentMapper.class);
    private final AttachmentMapping mapping = mock(AttachmentMapping.class);
    private final AttachmentManagementService service = new AttachmentManagementService(
            authorization, mapper, mock(MediaUploadRecordMapper.class), mapping,
            mock(AttachmentReferenceReader.class), mock(AttachmentHistoryReader.class));

    private void allowActivity() {
        when(authorization.current(9L)).thenReturn(new RbacModels.Decision(9, RbacModels.Source.ASSIGNMENT,
                "v", "c", LocalDateTime.now(), true,
                List.of(new RbacModels.Grant("source", "test", "ACTIVITY", "GLOBAL",
                        List.of("media:read"), null))));
    }

    @Test void filtersArePassedUnescapedAsBoundLiteralAndCountUsesFullQuery() {
        allowActivity();
        when(mapper.selectMine(any(), eq(9L), eq(List.of(TargetType.ACTIVITY.getCode())),
                eq(false), eq(List.of()), eq("文件%_!\\a"), eq(List.of("PDF", "WORD")))).thenAnswer(invocation -> {
            Page<?> page = invocation.getArgument(0);
            assertFalse(page.optimizeCountSql());
            assertEquals(2L, page.getCurrent());
            assertEquals(20L, page.getSize());
            page.setTotal(21L);
            return List.of();
        });
        when(mapping.toMetadataList(List.of())).thenReturn(List.of());
        var result = service.list(9L, 2, 20, "  文件%_!\\a  ", "PDF,WORD");
        assertEquals(21, result.totalItems());
        verify(mapper).selectMine(any(), eq(9L), eq(List.of(TargetType.ACTIVITY.getCode())),
                eq(false), eq(List.of()), eq("文件%_!\\a"), eq(List.of("PDF", "WORD")));
    }

    @Test void oldQueryDefaultHasNoFilterAndAllSevenKindsAreAccepted() {
        allowActivity();
        service.list(9L, 1, 20);
        verify(mapper).selectMine(any(), eq(9L), anyList(), eq(false), eq(List.of()), isNull(), eq(List.of()));
        service.list(9L, 1, 20, null, "IMAGE,VIDEO,PDF,WORD,POSTER,QR_CODE,LINK");
        verify(mapper).selectMine(any(), eq(9L), anyList(), eq(false), eq(List.of()), isNull(),
                eq(List.of("IMAGE","VIDEO","PDF","WORD","POSTER","QR_CODE","LINK")));
    }

    @Test void httpQueryBindsCsvAndLiteralAndRejectsRepeatedKeys() throws Exception {
        allowActivity();
        when(mapper.selectMine(any(), eq(9L), anyList(), eq(false), eq(List.of()),
                eq("文件%_!"), eq(List.of("PDF","WORD")))).thenAnswer(invocation -> {
            Page<?> page = invocation.getArgument(0);
            page.setTotal(17L);
            return List.of();
        });
        when(mapping.toMetadataList(List.of())).thenReturn(List.of());
        var controller = new cn.jualn.miniapp.module.media.web.attachment.CanonicalAttachmentController(
                null, null, null, new cn.jualn.miniapp.module.media.api.attachment.AttachmentConverter(), service);
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter())
                .addFilters(new cn.jualn.miniapp.common.web.AdminQueryNoStoreFilter()).build();
        cn.jualn.miniapp.security.AdminContextFixture.open(9L);
        try {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/admin/attachments")
                    .param("q", "文件%_!").param("kind", "PDF,WORD").param("page", "2").param("pageSize", "10")
                    .accept(org.springframework.http.MediaType.APPLICATION_JSON))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalItems").value(17))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.page").value(2));
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/admin/attachments")
                    .param("kind", "PDF", "WORD"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"));
            verify(mapper).selectMine(any(), eq(9L), anyList(), eq(false), eq(List.of()),
                    eq("文件%_!"), eq(List.of("PDF","WORD")));
            verifyNoMoreInteractions(mapper);
        } finally {
            cn.jualn.miniapp.security.AdminContextFixture.close();
        }
    }

    @Test void rejectsEmptyUnknownDuplicateAndOversizedParametersBeforeQuery() {
        allowActivity();
        for (String bad : List.of("", "PDF,", "PDF,PDF", "pdf", "XLSX", "PDF, WORD")) {
            assertEquals(400, assertThrows(ContractProblemException.class,
                    () -> service.list(9L, 1, 20, null, bad)).getStatus().value());
        }
        for (String bad : List.of("", "  ", "中".repeat(101))) {
            assertEquals(400, assertThrows(ContractProblemException.class,
                    () -> service.list(9L, 1, 20, bad, null)).getStatus().value());
        }
        verifyNoInteractions(mapper);
    }
}
