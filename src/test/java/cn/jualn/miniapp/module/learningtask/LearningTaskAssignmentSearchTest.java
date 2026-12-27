package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper.RecipientSearch;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import cn.jualn.miniapp.module.person.service.access.LearningRecipientReader;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LearningTaskAssignmentSearchTest {
    private static final LocalDateTime AT=LocalDateTime.of(2026,12,22,19,25);

    @Test void authorizedSearchUsesSameTaskAndFiltersForCountAndPageWithoutUnfilteredRead() {
        var authority=mock(TaskAuthority.class);
        var mapper=mock(LearningTaskSliceMapper.class);
        var displays=mock(LearningTaskRecipientDisplays.class);
        var reads=mock(LearningAssignmentReads.class);
        var search=new RecipientSearch("张%",null,false,List.of("p1"),List.of("o1"),AT);
        when(authority.authorize(TaskAction.READ,7L,null)).thenReturn(9L);
        when(displays.search(9L,7L,"张%")).thenReturn(search);
        when(mapper.searchPage(7L,"ACTIVE","COMPLETED",null,search,20L,20)).thenReturn(List.of());
        when(mapper.searchCount(7L,"ACTIVE","COMPLETED",null,search)).thenReturn(21);
        when(displays.assignments(9L,7L,List.of())).thenReturn(Map.of());
        var service=new LearningAssignmentQueries(reads,authority,mapper,mock(LearningTaskLedgerMapper.class),
                mock(LearningTaskQueries.class),displays,Clock.systemUTC());
        var result=service.assignments(7L,2,20,"ACTIVE","COMPLETED",null,"张%");
        assertEquals(21,result.totalItems());
        assertEquals(2,result.page());
        verify(mapper).searchPage(7L,"ACTIVE","COMPLETED",null,search,20L,20);
        verify(mapper).searchCount(7L,"ACTIVE","COMPLETED",null,search);
        verifyNoMoreInteractions(mapper);
        verifyNoInteractions(reads);
    }

    @Test void searchUsesExactPersonIdentifierOnlyAfterOperationCeilingIsKnown() {
        var scopes=mock(LearningTaskScopePolicy.class);
        var names=mock(LearningRecipientReader.class);
        var reader=new LearningTaskRecipientDisplays(scopes,mock(PersonBusinessScopes.class),mock(PersonCatalog.class),names);
        when(scopes.assignmentSearchCeilings(9L,7L)).thenReturn(List.of(new Target("PERSON","p1",null)));
        when(scopes.assignmentSearchAt()).thenReturn(AT);
        when(names.matchingStudentPerson("00123")).thenReturn("p1");
        var query=reader.search(9L,7L,"00123");
        assertEquals(List.of("p1"),query.personIds());
        assertEquals("p1",query.studentPersonId());
        assertFalse(query.platform());
        var order=inOrder(scopes,names);
        order.verify(scopes).assignmentSearchCeilings(9L,7L);
        order.verify(names).matchingStudentPerson("00123");

        when(scopes.assignmentSearchCeilings(9L,8L)).thenReturn(List.of());
        assertNull(reader.search(9L,8L,"secret").studentPersonId());
        verify(names,never()).matchingStudentPerson("secret");
    }

    @Test void searchSqlContainsTaskBoundLiteralNameAndVerifiedMembershipAndSharesCountPredicate() throws Exception {
        var configuration=new Configuration();
        for (var path:List.of("mapper/LearningRecipientMapper.xml","mapper/LearningTaskSliceMapper.xml")) {
            try (var input=getClass().getClassLoader().getResourceAsStream(path)) {
                assertNotNull(input);
                new XMLMapperBuilder(input,configuration,path,configuration.getSqlFragments()).parse();
            }
        }
        var query=new RecipientSearch("张%_","p1",false,List.of("p2"),List.of("o1"),AT);
        var args=new HashMap<String,Object>();
        args.put("task",7L); args.put("allocation","ACTIVE"); args.put("progress","PENDING_REVIEW"); args.put("user",null);
        args.put("search",query); args.put("offset",20L); args.put("limit",20);
        String mapper=LearningTaskSliceMapper.class.getName();
        var page=configuration.getMappedStatement(mapper+".searchPage").getBoundSql(args);
        var count=configuration.getMappedStatement(mapper+".searchCount").getBoundSql(args);
        var pageSql=page.getSql().replaceAll("\\s+"," ").trim();
        var countSql=count.getSql().replaceAll("\\s+"," ").trim();
        assertEquals(pageSql.substring(pageSql.indexOf("WHERE"),pageSql.indexOf("ORDER BY")).trim(),
                countSql.substring(countSql.indexOf("WHERE")).trim());
        assertTrue(pageSql.contains("a.task_id=?"),pageSql);
        assertTrue(pageSql.contains("a.allocation_status=?"),pageSql);
        assertTrue(pageSql.contains("a.progress=?"),pageSql);
        assertTrue(pageSql.contains("LOCATE(?,s.real_name)"),pageSql);
        assertTrue(pageSql.contains("LOCATE(?,u.nickname)"),pageSql);
        assertTrue(pageSql.contains("s.id=?"),pageSql);
        assertTrue(pageSql.contains("h.membership_verification='VERIFIED'"),pageSql);
        assertTrue(pageSql.contains("person_local_membership"),pageSql);
        assertTrue(pageSql.contains("b.verification_method IN"),pageSql);
        assertTrue(pageSql.contains("LIMIT ? OFFSET ?"),pageSql);
        assertFalse(pageSql.contains("张%_"),pageSql);
        assertEquals(page.getParameterMappings().size()-2,count.getParameterMappings().size());
        args.put("search",new RecipientSearch("x",null,true,List.of(),List.of(),AT));
        var platform=configuration.getMappedStatement(mapper+".searchPage").getBoundSql(args).getSql();
        assertFalse(platform.contains("person_membership"),platform);
        assertFalse(platform.contains("person_account_binding"),platform);
        args.put("search",new RecipientSearch("x",null,false,List.of(),List.of(),AT));
        var noCeiling=configuration.getMappedStatement(mapper+".searchPage").getBoundSql(args).getSql();
        assertTrue(noCeiling.contains("1=0"),noCeiling);
    }
}
