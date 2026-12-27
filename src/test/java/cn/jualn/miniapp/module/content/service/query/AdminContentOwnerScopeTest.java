package cn.jualn.miniapp.module.content.service.query;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.context.model.SaResponse;
import cn.dev33.satoken.context.model.SaStorage;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Grant;
import cn.jualn.miniapp.module.authorization.model.RbacModels.OwnerCapability;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.content.mapper.AdminContentListRow;
import cn.jualn.miniapp.module.content.mapper.AdminContentMapper;
import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminContentOwnerScopeTest {
    final RbacAuthorizationReader reader = mock(RbacAuthorizationReader.class);
    final AdminContentMapper mapper = mock(AdminContentMapper.class);
    final PostOrganizationService organization = mock(PostOrganizationService.class);
    final CommentGovernanceService comments = mock(CommentGovernanceService.class);
    final GrowthManagementTargets targets = mock(GrowthManagementTargets.class);
    final GrowthRecordAccess growth = mock(GrowthRecordAccess.class);
    final AdminContentPages service = new AdminContentPages(new CurrentAuthorization(reader), growth, targets,
            mapper, organization, new ContentItems(null, comments, growth));

    @BeforeEach void session() {
        var storage=mock(SaStorage.class);Map<String,Object> values=new HashMap<>();
        when(storage.get(anyString())).thenAnswer(i->values.get(i.getArgument(0)));
        when(storage.set(anyString(),any())).thenAnswer(i->{values.put(i.getArgument(0),i.getArgument(1));return storage;});
        when(storage.delete(anyString())).thenAnswer(i->{values.remove(i.getArgument(0));return storage;});
        SaManager.getSaTokenContext().setContext(mock(SaRequest.class),mock(SaResponse.class),storage);
        AdminStpUtil.STP_LOGIC.switchTo(9L);
    }
    @AfterEach void close(){SaManager.getSaTokenContext().clearContext();}
    @Test void ownerScopeReachesBothPageAndSummaryWithoutInventingAnArticleConsumer() {
        var root=new Grant("root","ROOT","AUTHORIZATION","GLOBAL",List.of("authorization:root-manage"),null);
        var caps=List.of(new OwnerCapability("root","POST","GLOBAL",List.of("content:read")),
                new OwnerCapability("root","ARTICLE","GLOBAL",List.of("content:read")),
                new OwnerCapability("unrelated","ACTIVITY","GLOBAL",List.of("content:read")));
        when(reader.read(9)).thenReturn(new Decision(9,Source.ASSIGNMENT,"v","c",LocalDateTime.now(),true,List.of(root),caps));
        service.pageContents(null);
        verify(mapper).selectPage(isNull(),isNull(),isNull(),isNull(),isNull(),eq("latest"),isNull(),isNull(),isNull(),isNull(),isNull(),isNull(),isNull(),eq(21),eq(List.of("POST")));
        verify(mapper).selectScopedSummary(null,List.of("POST"));
        verify(mapper,never()).selectSummary();
    }
    @Test void ordinaryRoleScopesArePreservedWithoutAddingRootPowers() {
        var grant=new Grant("ordinary","CONTENT_OPERATOR","OFFICIAL_CONTENT","GLOBAL",List.of("content:read"),null);
        when(reader.read(9)).thenReturn(new Decision(9,Source.ASSIGNMENT,"v","c",LocalDateTime.now(),true,List.of(grant)));
        service.pageContents(null);
        verify(mapper).selectScopedSummary(null,List.of("OFFICIAL_CONTENT"));
        verify(mapper).selectPage(isNull(),isNull(),isNull(),isNull(),isNull(),eq("latest"),isNull(),isNull(),isNull(),isNull(),isNull(),isNull(),isNull(),eq(21),eq(List.of("OFFICIAL_CONTENT")));
    }
    void formalReader() {
        var root=new Grant("root","ROOT","AUTHORIZATION","GLOBAL",List.of("authorization:root-manage"),null);
        var caps=List.of("POST","ACTIVITY","PUBLIC_EVENT").stream().map(n->new OwnerCapability("root",n,"GLOBAL",List.of("content:read"))).toList();
        when(reader.read(9)).thenReturn(new Decision(9,Source.ASSIGNMENT,"v","c",LocalDateTime.now(),true,List.of(root),caps));
    }
    @Test void newFiltersRequireExplicitPostAndUnknownDictionaryUsesQueryValidation() {
        formalReader();
        var missingType=ContentPageQuery.builder().postType("NORMAL").build();
        var missing=assertThrows(ContractProblemException.class,()->service.pageContents(missingType));
        assertEquals("/problems/validation-error",missing.getType());
        doThrow(PostProblems.problem(HttpStatus.BAD_REQUEST,"post-category-invalid","unknown"))
            .when(organization).validateFilter(999L,null);
        var unknown=assertThrows(ContractProblemException.class,
            ()->service.pageContents(ContentPageQuery.builder().type("post").categoryId(999L).build()));
        assertEquals("/problems/validation-error",unknown.getType());
        assertEquals("query",unknown.getErrors().get(0).in());verifyNoInteractions(mapper);
    }
    @Test void cursorCannotBeReusedAfterChangingAFilter() {
        formalReader();var row=new AdminContentListRow();row.setId(1L);row.setType("comment");row.setUpdatedAt(LocalDateTime.now());
        when(mapper.selectPage(any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any())).thenReturn(List.of(row,row));
        var platform = new ManagementTarget("POST",
                new ManagementTarget.BusinessTarget("PLATFORM", null));
        when(targets.locations(anyList())).thenReturn(Map.of("comment:1", new GrowthManagementTargets.Resolved(platform, null)));
        var first=service.pageContents(ContentPageQuery.builder().keyword("first").pageSize(1).build());
        clearInvocations(mapper);
        var failure=assertThrows(ContractProblemException.class,
            ()->service.pageContents(ContentPageQuery.builder().keyword("different").pageSize(1).cursor(first.getNextCursor()).build()));
        assertEquals("/problems/invalid-cursor",failure.getType());verifyNoInteractions(mapper);
    }

    @Test void commentContextUsesOneBoundedReadOfTheAuthorizedPage() {
        formalReader();
        var first = commentRow(11L);
        var second = commentRow(12L);
        var outsidePage = commentRow(13L);
        when(mapper.selectPage(any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any(),any()))
                .thenReturn(List.of(first, second, outsidePage));
        var platform = new ManagementTarget("POST", new ManagementTarget.BusinessTarget("PLATFORM", null));
        when(targets.locations(anyList())).thenReturn(Map.of(
                "comment:11", new GrowthManagementTargets.Resolved(platform, null),
                "comment:12", new GrowthManagementTargets.Resolved(platform, null)));
        var readable = new cn.jualn.miniapp.module.content.mapper.AdminCommentContextRow();
        readable.setCommentId(11L);
        readable.setTargetKind("POST"); readable.setLevel("REPLY");
        readable.setTargetId(41L); readable.setTargetTitle("readable title");
        readable.setTargetContentPreview("readable post");
        readable.setParentCommentId(51L); readable.setParentContentPreview("readable reply");
        var unavailable = new cn.jualn.miniapp.module.content.mapper.AdminCommentContextRow();
        unavailable.setCommentId(12L); unavailable.setTargetKind("POST"); unavailable.setLevel("ROOT");
        when(mapper.selectCommentContexts(List.of(11L,12L),true)).thenReturn(List.of(readable,unavailable));
        var page = service.pageContents(ContentPageQuery.builder().type("comment").pageSize(2).build());
        assertEquals(2,page.getItems().size());
        assertEquals("41",page.getItems().get(0).getCommentContext().targetId());
        assertEquals("51",page.getItems().get(0).getCommentContext().parentCommentId());
        assertEquals("ROOT",page.getItems().get(1).getCommentContext().level());
        org.junit.jupiter.api.Assertions.assertNull(page.getItems().get(1).getCommentContext().targetId());
        verify(mapper).selectCommentContexts(List.of(11L,12L),true);
    }

    private static AdminContentListRow commentRow(long id) {
        var row = new AdminContentListRow(); row.setId(id); row.setType("comment");
        row.setUpdatedAt(LocalDateTime.now()); return row;
    }

    @Test
    void growthSummaryCannotUseThePlatformScopeOrAnotherOrganization() {
        formalReader();
        when(growth.organizations(any(Decision.class), eq("POST_MODERATE"), eq("content:read")))
                .thenReturn(List.of("branch-a"));
        var outside = ContentPageQuery.builder().growthType("ALL").growthOrganizationId("branch-b").build();
        var failure = assertThrows(ContractProblemException.class, () -> service.pageContents(outside));
        assertEquals("/problems/growth-record-not-found", failure.getType());
        verifyNoInteractions(mapper);

        var inside = ContentPageQuery.builder().growthType("ALL").growthOrganizationId("branch-a").build();
        service.pageContents(inside);
        verify(mapper).selectGrowthPage(isNull(), isNull(), isNull(), isNull(), isNull(), eq("latest"),
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), eq("ALL"),
                eq("branch-a"), eq(List.of("branch-a")), eq(21), eq(List.of("POST")));
        verify(mapper).selectGrowthSummary(null, "ALL", "branch-a", List.of("branch-a"));
        verify(mapper, never()).selectSummary();
        verify(mapper, never()).selectScopedSummary(any(), any());
    }
}
