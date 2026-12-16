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
                    isNull(),isNull(),isNull(),isNull(),eq(50),isNull()))
                    .thenThrow(ContractProblemException.forbidden("无权限访问"));
            var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(new PointsNoStoreFilter()).build();
            mvc.perform(get("/v1/admin/points/service-records")).andExpect(status().isForbidden())
                    .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.type").value("/problems/forbidden"));
            var calls = inOrder(tokens, records);
            calls.verify(tokens).requireAuthenticatedSession();
            calls.verify(records).records(9L, true, null, null, null, null, null, null, null, 50, null);
            verify(tokens).requireAuthenticatedSession();
            verify(tokens,never()).requireAdminAccess();
            verifyNoInteractions(context.getBean(UserAccountService.class));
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
            ServiceHoursController.class,PointsProblemAdvice.class,GlobalExceptionHandler.class})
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
        @Bean PointApplicationAccess dependencies() { return mock(PointApplicationAccess.class); }
        @Bean PointAcceptanceSettingsService settings() { return mock(PointAcceptanceSettingsService.class); }
        @Bean PersonAuthentication authentication() { return mock(PersonAuthentication.class); }
    }
}
