package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.entity.MediaAttachment;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.ReplaceAttachments;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadCredentials;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadRecordService;
import cn.jualn.miniapp.module.media.service.upload.UploadGrants;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.third.cos.dto.CosUploadCredentialDTO;
import cn.jualn.miniapp.third.cos.service.CosService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaServiceImplTest {

    @Mock
    private AttachmentMapping mediaConverter;
    @Mock
    private MediaAttachmentMapper mediaAttachmentMapper;
    @Mock
    private SubjectExistenceService targetValidator;
    @Mock
    private CosService cosService;
    @Mock
    private MediaUploadRecordService uploadRecordService;

    private AttachmentLifecycle mediaService;
    private MediaUploadCredentials credentials;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                MediaAttachment.class);
        org.mockito.Mockito.lenient().when(mediaAttachmentMapper.insert(any(MediaAttachment.class))).thenReturn(1);
        org.mockito.Mockito.lenient().when(mediaAttachmentMapper.update(any(), any())).thenReturn(1);
        org.mockito.Mockito.lenient().when(mediaConverter.toMediaAttachmentList(any())).thenAnswer(invocation ->
                ((ReplaceAttachments) invocation.getArgument(0)).getAttachments().stream().map(a ->
                        MediaAttachment.builder().type(a.getType().getCode()).objectKey(a.getObjectKey())
                                .url(a.getUrl()).originalName(a.getOriginalName()).sortOrder(a.getSortOrder()).build()).toList());
        var delivery=org.mockito.Mockito.mock(cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls.class);
        org.mockito.Mockito.lenient().when(delivery.forKey(any())).thenReturn("https://api.example/v1/media/delivery/test");
        var provider=org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        org.mockito.Mockito.lenient().when(provider.getObject()).thenReturn(delivery);
        credentials = new MediaUploadCredentials(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), cosService, uploadRecordService);
        mediaService = new AttachmentLifecycle(mediaConverter, mediaAttachmentMapper, targetValidator, cosService,null,provider, uploadRecordService);
        org.springframework.test.util.ReflectionTestUtils.setField(mediaService,"growth",org.mockito.Mockito.mock(cn.jualn.miniapp.module.media.service.growth.GrowthMediaService.class));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        cn.jualn.miniapp.security.AdminContextFixture.close();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void generateUploadCredential_shouldBuildKeysInsideCurrentUserPrefix() {
        UserContext.setUserId(7L);
        CosUploadCredentialDTO credential = CosUploadCredentialDTO.builder().build();
        when(cosService.generateUploadCredential(any())).thenReturn(credential);

        assertEquals(UploadGrants.from(credential),
                credentials.generateUploadCredential(TargetType.POST, List.of("My Pic.JPG")));

        ArgumentCaptor<List<String>> captor = ArgumentCaptor.forClass(List.class);
        verify(cosService).generateUploadCredential(captor.capture());
        String objectKey = captor.getValue().get(0);
        assertTrue(objectKey.startsWith("post/upload/7/"));
        assertTrue(objectKey.endsWith("_mypic.jpg"));
    }

    @Test
    void retiredUnkeyedRegistrationCannotCreatePermanentAttachments() {
        assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,
                () -> mediaService.registerAttachment("POSTER","海报","https://cdn.example/poster.png",9L));
        verify(mediaAttachmentMapper,org.mockito.Mockito.never()).insert(any(MediaAttachment.class));
    }

    @Test
    void adminCredentialUsesExplicitOperatorEvenWhenUserContextIsDifferent() {
        UserContext.setUserId(7L);
        when(cosService.generateUploadCredential(any())).thenReturn(CosUploadCredentialDTO.builder().build());
        credentials.generateAdminUploadCredential(TargetType.EXAM, List.of("file.pdf"), 9L);
        ArgumentCaptor<List<String>> captor = ArgumentCaptor.forClass(List.class);
        verify(cosService).generateUploadCredential(captor.capture());
        assertTrue(captor.getValue().get(0).startsWith("exam/upload/9/"));
        verify(uploadRecordService).recordPending(org.mockito.ArgumentMatchers.eq(9L),
                org.mockito.ArgumentMatchers.eq(TargetType.EXAM), any(), any());
    }

    @Test
    void replaceAttachmentLinksValidatesRegistryBeforeReplacing() {
        var entity = MediaAttachment.builder().id(31L).registered(true).registeredBy(9L).retention("FORMAL").build();
        cn.jualn.miniapp.security.AdminContextFixture.open(9);
        when(mediaAttachmentMapper.selectByIds(java.util.Set.of(31L))).thenReturn(List.of(entity));
        when(mediaAttachmentMapper.lock(31L)).thenReturn(entity);
        when(mediaConverter.toMetadataList(List.of(entity))).thenReturn(List.of(AttachmentMetadata.builder().id(31L).build()));

        mediaService.replaceAttachmentLinks(TargetType.ACTIVITY, 7L, List.of(new AttachmentLink(31L, 0)));

        verify(mediaAttachmentMapper).selectByIds(java.util.Set.of(31L));
        verify(mediaAttachmentMapper).deleteLinks(TargetType.ACTIVITY.getCode(), 7L);
        verify(mediaAttachmentMapper).insertLink(TargetType.ACTIVITY.getCode(), 7L, 31L, 0);
    }

    @Test
    void generateUploadCredential_shouldRejectEmptyFileNames() {
        UserContext.setUserId(7L);

        assertThrows(ContractProblemException.class,
                () -> credentials.generateUploadCredential(TargetType.POST, List.of()));
        verify(cosService, never()).generateUploadCredential(any());
    }

    @Test
    void replaceAttachments_shouldDeriveTrustedUrlFromOwnedObjectKey() {
        UserContext.setUserId(7L);
        AttachmentDeclaration item = AttachmentDeclaration.builder()
                .type(MediaType.IMAGE)
                .objectKey("post/upload/7/image.jpg")
                .url("https://untrusted.example/image.jpg")
                .originalName("image.jpg")
                .sortOrder(0)
                .build();
        ReplaceAttachments replacement = ReplaceAttachments.builder()
                .targetType(TargetType.POST)
                .targetId(11L)
                .attachments(List.of(item))
                .build();
        when(uploadRecordService.prepareVerified(7L,TargetType.POST,"post/upload/7/image.jpg","IMAGE")).thenReturn("post/retained/7/image.jpg");

        mediaService.replaceAttachments(replacement);

        AttachmentDeclaration normalized = replacement.getAttachments().get(0);
        assertEquals("post/retained/7/image.jpg", normalized.getObjectKey());
        assertEquals("https://api.example/v1/media/delivery/test", normalized.getUrl());
        verify(mediaAttachmentMapper).insert(any(MediaAttachment.class));
    }

    @Test
    void replaceAttachments_shouldRejectAnotherUsersObjectKey() {
        UserContext.setUserId(7L);
        ReplaceAttachments replacement = ReplaceAttachments.builder()
                .targetType(TargetType.POST)
                .targetId(11L)
                .attachments(List.of(AttachmentDeclaration.builder()
                        .type(MediaType.IMAGE)
                        .objectKey("post/upload/8/image.jpg")
                        .url("https://cos.example/post/8/image.jpg")
                        .build()))
                .build();

        assertThrows(ContractProblemException.class, () -> mediaService.replaceAttachments(replacement));
        verify(mediaConverter, never()).toMediaAttachmentList(any());
    }

    @Test
    void replaceAttachments_shouldPersistDeletionIntentWithoutRemoteCall() {
        UserContext.setUserId(7L);
        when(mediaAttachmentMapper.selectList(any())).thenReturn(List.of(
                MediaAttachment.builder().id(41L).type(MediaType.IMAGE.getCode())
                        .objectKey("post/upload/7/old.jpg")
                        .url("https://cos.example/post/7/old.jpg")
                        .build()));
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        mediaService.replaceAttachments(ReplaceAttachments.builder()
                .targetType(TargetType.POST)
                .targetId(11L)
                .attachments(List.of())
                .build());

        verify(cosService, never()).deleteObject(any());
        assertEquals(0, TransactionSynchronizationManager.getSynchronizations().size());
        verify(uploadRecordService).requestDeletion("post/upload/7/old.jpg", TargetType.POST, 11L);
    }

    @Test
    void replaceAttachments_shouldRecoverObjectKeyFromExistingLegacyUrl() {
        UserContext.setUserId(7L);
        String publicUrl = "https://cos.example/post/7/kept.jpg";
        when(mediaAttachmentMapper.selectList(any())).thenReturn(List.of(
                MediaAttachment.builder().id(41L).type(MediaType.IMAGE.getCode())
                        .objectKey("post/upload/7/kept.jpg")
                        .url(publicUrl)
                        .build()));
        when(cosService.buildPublicUrl("post/upload/7/kept.jpg")).thenReturn(publicUrl);

        ReplaceAttachments replacement = ReplaceAttachments.builder()
                .targetType(TargetType.POST)
                .targetId(11L)
                .attachments(List.of(AttachmentDeclaration.builder()
                        .type(MediaType.IMAGE)
                        .url(publicUrl)
                        .build()))
                .build();

        mediaService.replaceAttachments(replacement);

        assertEquals("post/upload/7/kept.jpg", replacement.getAttachments().get(0).getObjectKey());
        verify(cosService, never()).deleteObject(any());
    }

    @Test
    void replaceAttachments_shouldAllowAuthorizedCallerToRetainExistingObject() {
        UserContext.setUserId(7L);
        String publicUrl = "https://cos.example/post/8/existing.jpg";
        when(mediaAttachmentMapper.selectList(any())).thenReturn(List.of(
                MediaAttachment.builder().id(41L).type(MediaType.IMAGE.getCode())
                        .objectKey("post/upload/8/existing.jpg")
                        .url(publicUrl)
                        .build()));
        when(cosService.buildPublicUrl("post/upload/8/existing.jpg")).thenReturn(publicUrl);

        mediaService.replaceAttachments(ReplaceAttachments.builder()
                .targetType(TargetType.POST)
                .targetId(11L)
                .attachments(List.of(AttachmentDeclaration.builder()
                        .type(MediaType.IMAGE)
                        .objectKey("post/upload/8/existing.jpg")
                        .url(publicUrl)
                        .build()))
                .build());

        verify(mediaAttachmentMapper).update(any(), any());
        verify(cosService, never()).deleteObject(any());
    }

    @Test
    void replaceAttachments_shouldRejectNewObjectWithoutUploadPrincipal() {
        ReplaceAttachments replacement = ReplaceAttachments.builder()
                .targetType(TargetType.POST)
                .targetId(11L)
                .attachments(List.of(AttachmentDeclaration.builder()
                        .type(MediaType.IMAGE)
                        .objectKey("post/upload/8/new.jpg")
                        .url("https://cos.example/post/8/new.jpg")
                        .build()))
                .build();

        assertThrows(ContractProblemException.class, () -> mediaService.replaceAttachments(replacement));
        verify(mediaConverter, never()).toMediaAttachmentList(any());
    }

}
