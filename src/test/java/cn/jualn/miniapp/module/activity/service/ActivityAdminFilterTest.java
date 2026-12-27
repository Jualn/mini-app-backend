package cn.jualn.miniapp.module.activity.service;

import cn.dev33.satoken.SaManager;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.model.ActivityAdminScope;
import cn.jualn.miniapp.module.activity.service.management.ActivityAdminQueries;
import cn.jualn.miniapp.module.activity.service.management.ActivityDraftService;
import cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement;
import cn.jualn.miniapp.module.activity.web.management.AdminActivityController;
import cn.jualn.miniapp.module.activity.web.management.AdminActivityConverter;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import java.util.*;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ActivityAdminFilterTest {
    @Test void restrictDoesNotBroadenMixedOrCoordinatorScope() {
        var scope = new ActivityAdminScope(true, Map.of("ORDINARY", Set.of(), "VOLUNTEERING", Set.of("A","B")));
        assertSame(scope,scope.restrict(null,null));
        assertEquals(new ActivityAdminScope(false, Map.of("VOLUNTEERING",Set.of("A"))),scope.restrict("A","VOLUNTEERING"));
        assertEquals(new ActivityAdminScope(false, Map.of("ORDINARY",Set.of("C"))),scope.restrict("C",null));
        assertEquals(new ActivityAdminScope(false, Map.of()),scope.restrict("C","VOLUNTEERING"));
        assertEquals(new ActivityAdminScope(false, Map.of()),scope.restrict(null,"SOCIAL_PRACTICE"));
        var coordinator = new ActivityAdminScope(false,Map.of("VOLUNTEERING",Set.of()));
        assertEquals(new ActivityAdminScope(false,Map.of("VOLUNTEERING",Set.of("A"))),coordinator.restrict("A","VOLUNTEERING"));
        assertEquals(new ActivityAdminScope(false,Map.of()),coordinator.restrict("A","SOCIAL_PRACTICE"));
    }

    @Test void httpScopeIsIdenticalForPageAndCount() throws Exception {
        var participation = mock(ActivityParticipationManagement.class);
        var mapper = mock(ActivityMapper.class);
        var timeline = mock(TimelineService.class);
        var origin = new ActivityAdminScope(true,Map.of("VOLUNTEERING",Set.of("A","B"),"SOCIAL_PRACTICE",Set.of()));
        var narrowed = new ActivityAdminScope(false,Map.of("VOLUNTEERING",Set.of("A")));
        when(participation.adminScope(9L)).thenReturn(origin);
        when(mapper.selectAdminActivityPage(narrowed,false,0,null,null,null,0,20)).thenReturn(List.of());
        when(timeline.listTimelinesByTargets(any(),anyList())).thenReturn(Map.of());
        var queries = new ActivityAdminQueries(participation,null,null,mapper,null,null,timeline);
        var mvc = MockMvcBuilders.standaloneSetup(new AdminActivityController(mock(ActivityDraftService.class),
                queries,new AdminActivityConverter(),null,null))
                .setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(
                        new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules())).build();
        var storage=mock(cn.dev33.satoken.context.model.SaStorage.class);
        Map<String,Object> state=new HashMap<>();
        when(storage.get(anyString())).thenAnswer(i->state.get(i.getArgument(0)));
        when(storage.set(anyString(),any())).thenAnswer(i->{state.put(i.getArgument(0),i.getArgument(1));return storage;});
        when(storage.delete(anyString())).thenAnswer(i->{state.remove(i.getArgument(0));return storage;});
        SaManager.getSaTokenContext().setContext(mock(cn.dev33.satoken.context.model.SaRequest.class),
                mock(cn.dev33.satoken.context.model.SaResponse.class),storage);
        AdminStpUtil.STP_LOGIC.switchTo(9L);
        try {
            mvc.perform(get("/v1/admin/activities").param("ownerOrganizationId","A")
                    .param("participationCategory","VOLUNTEERING").param("publishStatus","DRAFT"))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.totalItems").value(0));
            verify(mapper).selectAdminActivityPage(narrowed,false,0,null,null,null,0,20);
            verify(mapper).countAdminActivities(narrowed,false,0,null,null,null);
        } finally { SaManager.getSaTokenContext().clearContext(); }
    }

    @Test void pageAndCountUseSameOwnershipSql() throws Exception {
        var c=new Configuration();
        try(var in=getClass().getResourceAsStream("/mapper/ActivityAudienceProjection.xml")){
            assertNotNull(in);new XMLMapperBuilder(in,c,"ActivityAudienceProjection.xml",c.getSqlFragments()).parse();
        }
        try(var in=getClass().getResourceAsStream("/mapper/ActivityMapper.xml")){
            assertNotNull(in);new XMLMapperBuilder(in,c,"ActivityMapper.xml",c.getSqlFragments()).parse();
        }
        var params=new HashMap<String,Object>();
        params.put("scope",new ActivityAdminScope(false,Map.of("VOLUNTEERING",Set.of("A"))));
        params.put("deleted",false);params.put("publishStatus",0);params.put("lifecycleStatus",null);
        params.put("keyword",null);params.put("keywordId",null);params.put("offset",0);params.put("limit",20);
        for(var name:List.of("selectAdminActivityPage","countAdminActivities")){
            var bound=c.getMappedStatement(ActivityMapper.class.getName()+"."+name).getBoundSql(params);
            var sql=bound.getSql().replaceAll("\\s+"," ");
            assertTrue(sql.contains("m.activity_id=activity.id AND m.organization_id IS NOT NULL"));
            assertTrue(sql.contains("COALESCE(JSON_UNQUOTE(JSON_EXTRACT(m.participation_plan,'$.category')),'ORDINARY')=?"));
            assertTrue(sql.contains("m.organization_id IN"));
            assertEquals(1,bound.getParameterMappings().stream().filter(m->m.getProperty().contains("kind")).count());
            assertEquals(1,bound.getParameterMappings().stream().filter(m->m.getProperty().contains("unit")).count());
        }
    }
}
