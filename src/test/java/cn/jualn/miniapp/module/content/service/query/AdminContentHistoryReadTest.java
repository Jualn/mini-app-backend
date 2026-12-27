package cn.jualn.miniapp.module.content.service.query;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.context.model.SaResponse;
import cn.dev33.satoken.context.model.SaStorage;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.content.mapper.AdminContentDetailRow;
import cn.jualn.miniapp.module.content.mapper.AdminContentMapper;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.content.service.target.AdminQaContextReader;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.content.web.AdminContentConverter;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls;
import cn.jualn.miniapp.module.post.api.PostManagementRecord;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostCommunityMapper;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.governance.PostManagementQueries;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminContentHistoryReadTest {
    final RbacAuthorizationReader reader=mock(RbacAuthorizationReader.class);
    final CurrentAuthorization auth=new CurrentAuthorization(reader);
    final AdminContentMapper mapper=mock(AdminContentMapper.class);
    final PostMapper posts=mock(PostMapper.class);
    final PostCommunityMapper community=mock(PostCommunityMapper.class);
    final GrowthManagementTargets targets=mock(GrowthManagementTargets.class);
    final GrowthRecordAccess growth=mock(GrowthRecordAccess.class);
    final MediaQueries media=mock(MediaQueries.class);
    final MediaDeliveryUrls urls=new MediaDeliveryUrls(null);
    final PostOrganizationService organization=mock(PostOrganizationService.class);
    final CommentGovernanceService comments=mock(CommentGovernanceService.class);
    final cn.jualn.miniapp.module.post.service.author.PostEditingService editing=mock(cn.jualn.miniapp.module.post.service.author.PostEditingService.class);
    final ObjectProvider<cn.jualn.miniapp.module.post.service.author.PostEditingService> editor=mock(org.springframework.beans.factory.ObjectProvider.class);
    final PostManagementQueries lifecycle=new PostManagementQueries(posts,community,editor,auth,Clock.systemUTC());
    final ObjectProvider<MediaDeliveryUrls> delivery=mock(org.springframework.beans.factory.ObjectProvider.class);
    final AdminContentDetails details=new AdminContentDetails(auth,targets,growth,null,mapper,lifecycle,
            comments,organization,mock(AdminQaContextReader.class),new ContentItems(null,comments,growth),new ContentAttachments(media,delivery));
    final LocalDateTime date=LocalDateTime.of(2026,12,23,10,0);

    @BeforeEach void setup() {
        var storage=mock(SaStorage.class); Map<String,Object> values=new HashMap<>();
        when(storage.get(anyString())).thenAnswer(i->values.get(i.getArgument(0)));
        when(storage.set(anyString(),any())).thenAnswer(i->{values.put(i.getArgument(0),i.getArgument(1));return storage;});
        when(storage.delete(anyString())).thenAnswer(i->{values.remove(i.getArgument(0));return storage;});
        SaManager.getSaTokenContext().setContext(mock(SaRequest.class),mock(SaResponse.class),storage);
        AdminStpUtil.STP_LOGIC.switchTo(9L);
        when(reader.read(9)).thenReturn(decision(true));
        when(targets.resolve("post",91L)).thenReturn(new GrowthManagementTargets.Resolved(
                new ManagementTarget("POST",new ManagementTarget.BusinessTarget("PLATFORM",null)),null));
        when(organization.project(List.of(91L),List.of())).thenReturn(new PostOrganizationService.Projection(new HashMap<>(),new HashMap<>(),new HashMap<>()));
        when(community.historyFor(91L)).thenReturn(List.of(new PostManagementRecord(1L,9L,"TAKE_DOWN","历史原因",1L,date)));
        ReflectionTestUtils.setField(urls,"baseUrl","https://media.example.test");
        when(delivery.getObject()).thenReturn(urls);
        when(editor.getObject()).thenReturn(editing);
        when(editing.version(any())).thenReturn(new cn.jualn.miniapp.module.post.model.VersionedPostValue<>(null,"tag"));
    }
    @AfterEach void finish(){SaManager.getSaTokenContext().clearContext();}

    @Test void softDeletedDetailReturnsManagementFactsAndOnlyExactRetainedControlledMedia() {
        Post p=removed(true); assertFalse(PostPublicAccess.visible(p,date));
        // This is the actual failing live-subject assertion used by the ordinary metadata lookup.
        doThrow(ContractProblemException.notFound("帖子不存在")).when(media).listAttachments(TargetType.POST,91L);
        when(media.batchListSimpleAttachments(TargetType.POST,List.of(91L))).thenReturn(Map.of(91L,
                List.of(link(1L,91L),link(2L,91L),link(3L,91L),link(4L,91L),link(5L,999L))));
        when(media.batchGetAttachments(List.of(1L,2L,3L,4L))).thenReturn(Map.of(
                1L,metadata(1L,91L,false,"https://media.example.test/v1/media/files/123/content"),
                2L,metadata(2L,91L,true,"https://media.example.test/v1/media/files/124/content"),
                3L,metadata(3L,92L,false,"https://media.example.test/v1/media/files/125/content"),
                4L,metadata(4L,91L,false,"https://other.example.test/legacy.png")));
        var response=new AdminContentConverter().toDetailResponse(details.getContentDetail(AdminContentType.POST,91L));
        assertEquals("removed",response.getStatus()); assertEquals("保留历史内容",response.getContent());
        assertTrue(response.getCommunityLifecycle().authorDeleted());
        assertEquals("PRIVATE",response.getCommunityLifecycle().visibility());
        assertEquals(1,response.getManagementHistory().size()); assertTrue(response.getAvailableActions().isEmpty());
        assertNull(response.getEditableEtag()); assertEquals(1,response.getAttachments().size());
        assertEquals("https://media.example.test/v1/admin/media/files/123/content",response.getAttachments().get(0).getUrl());
        verify(media,never()).listAttachments(TargetType.POST,91L);
    }

    @Test void adminHiddenWithoutAuthorDeletionUsesExistingLiveMediaAndRestoreEligibility() {
        Post p=removed(false); assertFalse(PostPublicAccess.visible(p,date));
        when(media.listAttachments(TargetType.POST,91L)).thenReturn(List.of(metadata(1L,91L,false,"https://media.example.test/v1/media/files/123/content")));
        var detail=details.getContentDetail(AdminContentType.POST,91L);
        assertTrue(detail.getCommunityLifecycle().adminHidden()); assertFalse(detail.getCommunityLifecycle().authorDeleted());
        assertEquals(List.of("restore"),detail.getAvailableActions()); assertEquals("tag",detail.getEditableEtag());
        assertEquals(1,detail.getAttachments().size()); verify(media).listAttachments(TargetType.POST,91L);
        verify(media,never()).batchListSimpleAttachments(any(),any());
    }

    @Test void missingReadPermissionNeverReadsHistoricalRowOrMedia() {
        when(reader.read(9)).thenReturn(decision(false));
        assertThrows(ContractProblemException.class,()->details.getContentDetail(AdminContentType.POST,91L));
        verifyNoInteractions(mapper,media,posts);
    }

    private Post removed(boolean authorDeleted) {
        var p=Post.builder().id(91L).postType("NORMAL").status(authorDeleted?4:2).auditStatus(1)
                .adminHidden(true).deletedAt(authorDeleted?date:null).acceptedAt(date).auditRevision(1L).build();
        when(posts.includingDeleted(91L)).thenReturn(p);
        var row=new AdminContentDetailRow(); row.setId(91L);row.setType("post");row.setPostType("NORMAL");
        row.setAuthorId(2L);row.setStatus("removed");row.setContent("保留历史内容");row.setDeletedAt(p.getDeletedAt());
        when(mapper.selectPostDetail(91L)).thenReturn(row);return p;
    }
    private AttachmentSummary link(long id,long target){return AttachmentSummary.builder().id(id).targetId(target).build();}
    private AttachmentMetadata metadata(long id,long target,boolean deleted,String url){return AttachmentMetadata.builder().id(id)
            .targetId(target).targetType(TargetType.POST.getCode()).type(MediaType.IMAGE).deleted(deleted).url(url).build();}
    private RbacModels.Decision decision(boolean read){return new RbacModels.Decision(9,RbacModels.Source.ASSIGNMENT,"v","c",date,true,
            List.of(new RbacModels.Grant("a","mod","POST","GLOBAL",read?List.of("content:read","post:curate","post:dispose"):List.of(),null)));}
}
