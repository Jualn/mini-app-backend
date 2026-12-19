package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.TestMediaService;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentTarget;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AttachmentReadServiceTest {
    @Test void postFileEntryUsesLiveVisibilityAndNeverPublishesCandidates() {
        var media=mock(TestMediaService.class);var mapper=mock(cn.jualn.miniapp.module.post.mapper.PostMapper.class);
        var post=cn.jualn.miniapp.module.post.entity.Post.builder().id(55L).status(2).auditStatus(1).postType("NORMAL").adminHidden(false).build();
        when(mapper.selectById(55L)).thenReturn(post);
        var service=new AttachmentReads(media,media,mock(ActivityPublicAccess.class),mock(PublicEventPublicAccess.class),mock(cn.jualn.miniapp.module.officialcontent.api.OfficialContentVisibility.class),mock(cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions.class),new cn.jualn.miniapp.module.post.service.access.PostPublicAccess(mapper));
        var access=(cn.jualn.miniapp.module.post.service.access.PostPublicAccess)org.springframework.test.util.ReflectionTestUtils.getField(service,"posts");
        var growth=mock(org.springframework.beans.factory.ObjectProvider.class);
        when(growth.getObject()).thenReturn(mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess.class));
        org.springframework.test.util.ReflectionTestUtils.setField(access,"growth",growth);
        var file=AttachmentMetadata.builder().id(91L).retention("FORMAL").build();when(media.getAttachment(91L)).thenReturn(file);when(media.listAttachmentTargets(91L)).thenReturn(List.of(new AttachmentTarget(1,55L)));
        assertSame(file,service.getPublicAttachment(91L));post.setAdminHidden(true);assertThrows(ContractProblemException.class,()->service.getPublicAttachment(91L));
        post.setAdminHidden(false);post.setAuditStatus(0);post.setCommunityVersion(true);post.setTemporaryVisibleUntil(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai")).minusSeconds(1));assertThrows(ContractProblemException.class,()->service.getPublicAttachment(91L));
        post.setAuditStatus(1);file.setRetention("CANDIDATE");assertThrows(ContractProblemException.class,()->service.getPublicAttachment(91L));
    }
    @Test void officialSubjectControlsItsRegisteredAttachment() {
        var media = mock(TestMediaService.class);
        var official = org.mockito.Mockito.mock(cn.jualn.miniapp.module.officialcontent.api.OfficialContentVisibility.class);
        var service = new AttachmentReads(media,media, mock(ActivityPublicAccess.class), mock(PublicEventPublicAccess.class), official, org.mockito.Mockito.mock(cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions.class),org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.access.PostPublicAccess.class));
        var value = AttachmentMetadata.builder().id(7L).build();
        when(media.getAttachment(7L)).thenReturn(value);
        when(media.listAttachmentTargets(7L)).thenReturn(List.of(new AttachmentTarget(7, 10L)));
        when(official.isPubliclyVisible(10L)).thenReturn(true);
        assertSame(value, service.getPublicAttachment(7L));
        when(official.isPubliclyVisible(10L)).thenReturn(false);
        assertThrows(ContractProblemException.class, () -> service.getPublicAttachment(7L));
    }

    @Test
    void subjectOwnerControlsVisibilityWithoutLoadingPublicDetail() {
        var media = mock(TestMediaService.class);
        var activities = mock(ActivityPublicAccess.class);
        var events = mock(PublicEventPublicAccess.class);
        var service = new AttachmentReads(media,media, activities, events, org.mockito.Mockito.mock(cn.jualn.miniapp.module.officialcontent.api.OfficialContentVisibility.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions.class),org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.access.PostPublicAccess.class));
        var value = AttachmentMetadata.builder().id(1L).targetId(2L).targetType(TargetType.ACTIVITY.getCode()).build();
        when(media.getAttachment(1L)).thenReturn(value);
        when(media.listAttachmentTargets(1L)).thenReturn(List.of(
                new AttachmentTarget(TargetType.ACTIVITY.getCode(), 2L)));
        when(activities.isPubliclyVisible(2L)).thenReturn(true);
        assertSame(value, service.getPublicAttachment(1L));
        when(activities.isPubliclyVisible(2L)).thenReturn(false);
        assertThrows(ContractProblemException.class, () -> service.getPublicAttachment(1L));
        verifyNoInteractions(events);
    }
}
