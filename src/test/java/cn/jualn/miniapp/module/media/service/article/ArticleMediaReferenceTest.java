package cn.jualn.miniapp.module.media.service.article;

import cn.jualn.miniapp.module.media.entity.MediaAttachment;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.service.attachment.AttachmentMapping;
import cn.jualn.miniapp.module.media.service.inspection.ArticleDocumentInspector;
import cn.jualn.miniapp.module.media.service.inspection.ManagedArticleMediaInspector;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadRecordService;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.access.ArticleAuthorization;
import cn.jualn.miniapp.third.cos.service.CosService;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArticleMediaReferenceTest {
    @Test void articleCanSaveBasicVideoWithoutWeakeningImageAndResourceChecks() {
        var mapper = mock(MediaAttachmentMapper.class);
        var converter = mock(AttachmentMapping.class);
        var service = new ArticleMediaService(mapper, mock(MediaUploadRecordMapper.class), converter,
                mock(CosService.class), mock(MediaUploadRecordService.class), mock(ArticleMediaWriter.class),
                mock(ManagedArticleMediaInspector.class), mock(ArticleAuthorization.class));
        var video = MediaAttachment.builder().id(1L).registered(true).verified(true).kind("VIDEO")
                .objectKey("article/retained/9/video").contentType("video/mp4").sizeBytes(12L).build();
        when(mapper.selectBatchIds(anyCollection())).thenReturn(List.of(video));
        when(converter.toMetadataList(anyList())).thenReturn(List.of(AttachmentMetadata.builder().id(1L).build()));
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
    @Test void documentReferenceMustPointToVerifiedRetainedMedia() {
        var mapper = mock(MediaAttachmentMapper.class);
        var converter = mock(AttachmentMapping.class);
        var cos = mock(CosService.class);
        var inspector = mock(ManagedArticleMediaInspector.class);
        var service = new ArticleMediaService(mapper, mock(MediaUploadRecordMapper.class), converter,
                cos, mock(MediaUploadRecordService.class), mock(ArticleMediaWriter.class),
                inspector, mock(ArticleAuthorization.class));
        var document = MediaAttachment.builder().id(1L).registered(true).verified(true).kind("PDF")
                .objectKey("article/retained/9/pdf").originalName("material.pdf")
                .contentType("application/pdf").sizeBytes(ArticleDocumentInspector.MAX_BYTES).build();
        when(mapper.selectBatchIds(anyCollection())).thenReturn(List.of(document));
        when(converter.toMetadataList(anyList())).thenReturn(List.of(AttachmentMetadata.builder().id(1L).build()));

        assertEquals(1, service.requireDocuments(List.of(1L)).size());
        document.setObjectKey("article/upload/9/pdf");
        assertThrows(ContractProblemException.class, () -> service.requireDocuments(List.of(1L)));
        document.setObjectKey("article/retained/9/pdf");
        document.setVerified(false);
        assertThrows(ContractProblemException.class, () -> service.requireDocuments(List.of(1L)));
        document.setVerified(true);
        document.setSizeBytes(ArticleDocumentInspector.MAX_BYTES + 1);
        assertThrows(ContractProblemException.class, () -> service.requireDocuments(List.of(1L)));
        verifyNoInteractions(cos, inspector);
    }
}
