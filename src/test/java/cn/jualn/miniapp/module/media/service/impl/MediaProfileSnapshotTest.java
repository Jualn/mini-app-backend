package cn.jualn.miniapp.module.media.service.impl;

import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.media.converter.MediaConverter;
import cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper;
import cn.jualn.miniapp.module.media.service.MediaUploadRecordService;
import cn.jualn.miniapp.third.cos.service.CosService;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class MediaProfileSnapshotTest {
    private final CosService cos = mock(CosService.class);
    private final MediaUploadRecordService records = mock(MediaUploadRecordService.class);
    private final MediaServiceImpl media = new MediaServiceImpl(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), mock(MediaConverter.class), mock(MediaAttachmentMapper.class),
            mock(SubjectExistenceService.class), cos,null,null, records, org.mockito.Mockito.mock(cn.jualn.miniapp.module.media.service.ArticleMediaService.class));
    @BeforeEach void setup() { UserContext.setUserId(7L); }
    @AfterEach void close() { UserContext.clear(); }
    @Test void profileUsesTheOwnerVerifiedSnapshotAndServerUrl() {
        when(records.prepareVerified(7L,TargetType.USER,"user/upload/7/source.png","IMAGE")).thenReturn("user/retained/7/snapshot");
        when(cos.buildPublicUrl("user/retained/7/snapshot")).thenReturn("https://media.example/snapshot");
        var value=media.prepareProfileSnapshot("user/upload/7/source.png");
        assertEquals("user/retained/7/snapshot",value.objectKey());assertEquals("https://media.example/snapshot",value.url());
        verify(records).prepareVerified(7L,TargetType.USER,"user/upload/7/source.png","IMAGE");
    }
    @Test void ineligibleUploadsCannotProduceProfileSnapshots() {
        doThrow(ContractProblemException.conflict("conflict", "操作不合法")).when(records).prepareVerified(eq(7L),eq(TargetType.USER),anyString(),eq("IMAGE"));
        assertThrows(ContractProblemException.class,()->media.prepareProfileSnapshot("user/upload/8/source.png"));
        verify(cos,never()).buildPublicUrl(anyString());
    }
    @Test void unknownPreparationCannotBeTreatedAsSuccessfulProfileSave() {
        doThrow(new cn.jualn.miniapp.common.exception.ContractProblemException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"/problems/service-unavailable","unknown"))
            .when(records).prepareVerified(7L,TargetType.USER,"user/upload/7/source.png","IMAGE");
        assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,()->media.prepareProfileSnapshot("user/upload/7/source.png"));
        verify(records,never()).bindPending(any(),any(),any(),any());
    }
}
