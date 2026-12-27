package cn.jualn.miniapp.module.points;

import cn.jualn.miniapp.module.points.service.acceptance.PointAcceptanceSettingsService;
import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy;
import cn.jualn.miniapp.module.points.service.application.PointApplicationAccess;
import cn.jualn.miniapp.module.points.service.application.PointApplicationQueries;
import cn.jualn.miniapp.module.points.web.PointsNoStoreFilter;
import cn.jualn.miniapp.module.points.web.PointsProblemAdvice;
import cn.jualn.miniapp.module.points.web.acceptance.PointAcceptanceSettingsController;
import cn.jualn.miniapp.module.points.web.application.PointsController;
import cn.jualn.miniapp.module.points.web.hours.ServiceHoursController;
import cn.jualn.miniapp.module.points.web.hours.DutyPlanController;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.hours.DutyPlans;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import com.fasterxml.jackson.databind.ObjectMapper;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.web.ContextInterceptor;
import cn.jualn.miniapp.config.WebMvcConfig;
import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.jualn.miniapp.module.points.service.hours.ServiceHoursService;
import cn.jualn.miniapp.module.points.service.hours.ServiceSchedule;
import cn.jualn.miniapp.module.points.service.hours.ServiceRecordQueries;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Shared interceptor routing only. Session store and owning policy are test doubles. */
class PointsEntryRoutingTest {
    @Test void validAdminSessionWithoutPointsCapabilityIs403WithoutLegacyGrantLoginCheck() throws Exception {
        try(var context=new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();
            var tokens=context.getBean(AdminTokenService.class);
            when(tokens.requireAuthenticatedSession()).thenReturn(9L);
            var records = context.getBean(ServiceRecordQueries.class);
            when(records.records(eq(9L),eq(true),isNull(),isNull(),isNull(),
                    isNull(),isNull(),isNull(),isNull(),isNull(),eq(50),isNull()))
                    .thenThrow(ContractProblemException.forbidden("无权限访问"));
            var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(new PointsNoStoreFilter()).build();
            mvc.perform(get("/v1/admin/points/service-records")).andExpect(status().isForbidden())
                    .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.type").value("/problems/forbidden"));
            var calls = inOrder(tokens, records);
            calls.verify(tokens).requireAuthenticatedSession();
            calls.verify(records).records(9L, true, null, null, null, null, null, null, null, null, 50, null);
            verify(tokens).requireAuthenticatedSession();
            verify(tokens,never()).requireAdminAccess();
            verifyNoInteractions(context.getBean(UserAccountService.class));
        }
    }
    @Test void optionalItemFilterReachesExistingRecordRoute() throws Exception {
        try(var context=new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();
            var tokens=context.getBean(AdminTokenService.class);
            when(tokens.requireAuthenticatedSession()).thenReturn(9L);
            var records=context.getBean(ServiceRecordQueries.class);
            when(records.records(9L,true,"org","person","session","item","DUTY_SERVICE",null,null,null,50,null))
                    .thenReturn(new cn.jualn.miniapp.module.points.model.PointsPage.PageResult<>(java.util.List.of(),null));
            var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(new PointsNoStoreFilter()).build();
            mvc.perform(get("/v1/admin/points/service-records").param("organizationId","org").param("personId","person")
                    .param("sessionId","session").param("itemId","item").param("category","DUTY_SERVICE"))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.items").isEmpty());
            verify(records).records(9L,true,"org","person","session","item","DUTY_SERVICE",null,null,null,50,null);
        }
    }
    @Test void dutyStatisticsUseRealAdminIngressAndExactPlanScope() throws Exception {
        try(var context=new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();
            var tokens=context.getBean(AdminTokenService.class);
            var mapper=context.getBean(DutyPlanMapper.class);
            var authorization=context.getBean(ServiceHoursAuthorization.class);
            var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(new PointsNoStoreFilter()).build();
            String workload="/v1/admin/duty-plans/plan/workloads";
            String summary="/v1/admin/duty-plans/plan/recognition-summary";
            String occurrences="/v1/admin/duty-plans/plan/occurrences";
            when(tokens.requireAuthenticatedSession()).thenThrow(ContractProblemException.unauthorized("missing session"));
            for(String route : java.util.List.of(workload,summary,occurrences))
                mvc.perform(get(route)).andExpect(status().isUnauthorized())
                        .andExpect(header().string("Cache-Control","no-store"));
            verifyNoInteractions(mapper,authorization);
            doReturn(9L).when(tokens).requireAuthenticatedSession();
            when(mapper.plan("plan",false)).thenReturn(new DutyPlanMapper.Plan("plan","other-org",null,"DRAFT",1,
                    """
                    {"title":"Office","location":"Room","period":{"from":"2026-12-23","through":"2027-01-01"},
                     "rotation":"FIXED","groups":[{"groupId":"a","name":"A","personIds":["alice"]}],
                     "slots":[{"slotId":"wed","weekday":3,"startsAt":"08:30","endsAt":"09:30","groupId":"a"}],
                     "attendanceRule":{"mode":"FIXED","minutes":60},"credit":{"enabled":false}}
                    """,java.time.LocalDateTime.of(2026,12,23,0,0)));
            when(mapper.planVersion("plan")).thenReturn(1L);
            when(context.getBean(ServiceHoursMapper.class).now()).thenReturn(java.time.LocalDateTime.of(2026,12,23,0,0));
            when(authorization.read(eq(9L),any(ServiceHoursAuthorization.Duty[].class)))
                    .thenReturn(new ServiceHoursAuthorization.Scope(false,java.util.Set.of("own-org")));
            for(String route : java.util.List.of(workload,summary,occurrences))
                mvc.perform(get(route)).andExpect(status().isNotFound())
                        .andExpect(header().string("Cache-Control","no-store"));
            when(authorization.read(eq(9L),any(ServiceHoursAuthorization.Duty[].class)))
                    .thenReturn(new ServiceHoursAuthorization.Scope(false,java.util.Set.of("other-org")));
            mvc.perform(get(workload)).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.nextCursor").doesNotExist());
            mvc.perform(get(summary)).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.scheduledSessionCount").value(0))
                    .andExpect(jsonPath("$.recognizedMinutes").value(0));
            mvc.perform(get(workload).param("from","2026-12-23")).andExpect(status().isBadRequest());
            mvc.perform(get(workload).param("cursor","invalid")).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value("/problems/invalid-cursor"));
            mvc.perform(get(occurrences).param("recognitionStatus","PENDING")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items").isEmpty());
            mvc.perform(get(occurrences).param("recognitionStatus","INVALID")).andExpect(status().isBadRequest());
            when(mapper.planVersion("plan")).thenReturn(2L);
            mvc.perform(get(summary)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.type").value("/problems/service-stale-version"));
            verify(mapper,never()).workloads(anyString(),anyString(),anyString(),any(),any(),any(),any(),anyInt(),anyInt());
            verify(mapper,never()).recognitionSessions(anyString(),anyString(),anyString(),any(),any());
            verify(tokens,never()).requireAdminAccess();
        }
    }
    @Test void newDutyReadAndConflictPathsUseAuthenticatedAdminIngressAndNoStore() throws Exception {
        try(var context=new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();
            var tokens=context.getBean(AdminTokenService.class);
            var reads=context.getBean(cn.jualn.miniapp.module.points.service.hours.DutyPlanReadQueries.class);
            var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(new PointsNoStoreFilter()).build();
            var cross=get("/v1/admin/duty-occurrences").param("organizationId","org")
                    .param("from","2026-12-23").param("through","2026-12-25");
            var conflict=org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/admin/duty-schedule-conflicts:check")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{}");
            when(tokens.requireAuthenticatedSession()).thenThrow(ContractProblemException.unauthorized("missing session"));
            mvc.perform(cross).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control","no-store"));
            mvc.perform(conflict).andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control","no-store"));
            verifyNoInteractions(reads,context.getBean(DutyPlanMapper.class));
            doReturn(9L).when(tokens).requireAuthenticatedSession();
            when(reads.crossOccurrences(9L,"org",null,"2026-12-23","2026-12-25",null,null,null,false,50,null))
                    .thenReturn(java.util.Map.of("items",java.util.List.of()));
            mvc.perform(cross).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.items").isEmpty());
            verify(reads).crossOccurrences(9L,"org",null,"2026-12-23","2026-12-25",null,null,null,false,50,null);
            verify(tokens,never()).requireAdminAccess();
        }
    }
    @Test void acceptanceSettingsUseAdminSessionAndTheirOwnManagementBoundary() throws Exception {
        try(var context=new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();
            var tokens=context.getBean(AdminTokenService.class);
            when(tokens.requireAuthenticatedSession()).thenReturn(9L);
            var authentication = context.getBean(PersonAuthentication.class);
            var settings = context.getBean(PointAcceptanceSettingsService.class);
            when(authentication.actor()).thenReturn(9L);
            when(settings.list(9L,1,20))
                    .thenThrow(ContractProblemException.forbidden("无权限访问"));
            var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(new PointsNoStoreFilter()).build();
            mvc.perform(get("/v1/admin/points/accepting-organizations")).andExpect(status().isForbidden())
                    .andExpect(header().string("Cache-Control","no-store"));
            var calls = inOrder(tokens, authentication, settings);
            calls.verify(tokens).requireAuthenticatedSession();
            calls.verify(authentication).actor();
            calls.verify(settings).list(9L,1,20);
            verify(tokens).requireAuthenticatedSession();
            verify(tokens,never()).requireAdminAccess();
            verifyNoInteractions(context.getBean(PointApplicationAccess.class), context.getBean(PointApplicationQueries.class),
                    context.getBean(UserAccountService.class));
        }
    }
    @Test void retiredIntegerPointsEndpointsHaveNoHandler() {
        try(var context=new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();
            var routes = context.getBean("requestMappingHandlerMapping",
                    org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping.class)
                    .getHandlerMethods().keySet().stream().flatMap(mapping -> mapping.getPatternValues().stream()).toList();
            org.junit.jupiter.api.Assertions.assertFalse(routes.contains("/v1/admin/points/statistics/persons"));
            org.junit.jupiter.api.Assertions.assertFalse(routes.contains("/v1/users/me/points/applications"));
            org.junit.jupiter.api.Assertions.assertTrue(routes.contains("/v1/admin/points/service-records"));
        }
    }
    @Configuration @EnableWebMvc
    @Import({WebMvcConfig.class,ContextInterceptor.class,PointsController.class,PointAcceptanceSettingsController.class,
            ServiceHoursController.class,DutyPlanController.class,cn.jualn.miniapp.module.points.web.hours.DutyPlanReadController.class,PointsProblemAdvice.class,GlobalExceptionHandler.class})
    static class Config {
        @Bean cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal audit() {return mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class);}
        @Bean AdminTokenService tokens() { return mock(AdminTokenService.class); }
        @Bean UserAccountService users() { return mock(UserAccountService.class); }
        @Bean cn.jualn.miniapp.module.points.mapper.PointsR3Mapper queries() {return mock(cn.jualn.miniapp.module.points.mapper.PointsR3Mapper.class);}
        @Bean PointsAcceptancePolicy acceptance() {return mock(PointsAcceptancePolicy.class);}
        @Bean PointApplicationQueries points() { return mock(PointApplicationQueries.class); }
        @Bean ServiceSchedule serviceSchedule() { return mock(ServiceSchedule.class); }
        @Bean ServiceRecordQueries serviceRecordQueries() { return mock(ServiceRecordQueries.class); }
        @Bean ServiceHoursService serviceHours() { return mock(ServiceHoursService.class); }
        @Bean cn.jualn.miniapp.module.points.service.hours.DutyPlanReadQueries dutyReadQueries() { return mock(cn.jualn.miniapp.module.points.service.hours.DutyPlanReadQueries.class); }
        @Bean DutyPlanMapper dutyPlanMapper() { return mock(DutyPlanMapper.class); }
        @Bean ServiceHoursAuthorization serviceHoursAuthorization() { return mock(ServiceHoursAuthorization.class); }
        @Bean ServiceHoursMapper serviceHoursMapper() { return mock(ServiceHoursMapper.class); }
        @Bean DutyPlans dutyPlans(DutyPlanMapper mapper,ServiceHoursMapper store,ServiceHoursAuthorization authorization) {
            return new DutyPlans(mapper,store,authorization,mock(PersonBusinessScopes.class),new ObjectMapper());
        }
        @Bean PointApplicationAccess dependencies() { return mock(PointApplicationAccess.class); }
        @Bean PointAcceptanceSettingsService settings() { return mock(PointAcceptanceSettingsService.class); }
        @Bean PersonAuthentication authentication() { return mock(PersonAuthentication.class); }
    }
}
