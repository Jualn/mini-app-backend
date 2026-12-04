package cn.jualn.miniapp.module.media.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.ArticleAuthorization;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import cn.jualn.miniapp.module.media.converter.MediaConverter;
import cn.jualn.miniapp.module.media.entity.MediaAttachment;
import cn.jualn.miniapp.module.media.mapper.*;
import cn.jualn.miniapp.third.cos.service.CosService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleMediaReferenceTest {
    @Test void articleCanSaveBasicVideoWithoutWeakeningImageAndResourceChecks() {
        var mapper = mock(MediaAttachmentMapper.class);
        var converter = mock(MediaConverter.class);
        var service = new ArticleMediaService(mapper, mock(MediaUploadRecordMapper.class), converter,
                mock(CosService.class), mock(MediaUploadRecordService.class), mock(ArticleMediaWriter.class),
                mock(ManagedArticleMediaInspector.class), mock(ArticleAuthorization.class));
        var video = MediaAttachment.builder().id(1L).registered(true).verified(true).kind("VIDEO")
                .objectKey("article/retained/9/video").contentType("video/mp4").sizeBytes(12L).build();
        when(mapper.selectBatchIds(anyCollection())).thenReturn(List.of(video));
        when(converter.toBOList(anyList())).thenReturn(List.of(MediaAttachmentBO.builder().id(1L).build()));
        assertEquals(1, service.requireAttachments(Map.of(1L, "VIDEO")).size());
        video.setWidth(1920);
        assertThrows(ContractProblemException.class, () -> service.requireAttachments(Map.of(1L, "VIDEO")));
        video.setHeight(1080); video.setDurationSeconds(30d);
        assertDoesNotThrow(() -> service.requireAttachments(Map.of(1L, "VIDEO")));
        video.setVerified(false);
        assertThrows(ContractProblemException.class, () -> service.requireAttachments(Map.of(1L, "VIDEO")));
        video.setVerified(true); video.setSizeBytes(209715201L);
        assertThrows(ContractProblemException.class, () -> service.requireAttachments(Map.of(1L, "VIDEO")));
        video.setSizeBytes(12L); video.setKind("IMAGE"); video.setContentType("image/png"); video.setWidth(null);
        assertThrows(ContractProblemException.class, () -> service.requireAttachments(Map.of(1L, "IMAGE")));
    }
    @Test void imageOnlyPdfContributesItsDisplayNameToPublicationText() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var pdf = new PDDocument()) {
            var page = new PDPage();
            pdf.addPage(page);
            try (var content = new PDPageContentStream(pdf, page)) {
                var scan = new BufferedImage(12, 12, BufferedImage.TYPE_BYTE_GRAY);
                content.drawImage(LosslessFactory.createFromImage(pdf, scan), 0, 0);
            }
            pdf.save(bytes);
        }
        byte[] scan = bytes.toByteArray();
        var cos = mock(CosService.class);
        doAnswer(call -> {
            Files.write(call.getArgument(1), scan);
            return null;
        }).when(cos).downloadObject(anyString(), any(Path.class), anyLong());
        var service = new ArticleMediaService(mock(MediaAttachmentMapper.class), mock(MediaUploadRecordMapper.class),
                mock(MediaConverter.class), cos, mock(MediaUploadRecordService.class), mock(ArticleMediaWriter.class),
                new ManagedArticleMediaInspector(cos, new ObjectMapper()), mock(ArticleAuthorization.class));
        var file = MediaAttachmentBO.builder().id(1L).originalName("scan.pdf")
                .objectKey("article/retained/9/scan").contentType("application/pdf").sizeBytes((long) scan.length).build();

        assertEquals("scan.pdf\n\n", service.publicationDocumentText(List.of(file)));
    }

}
