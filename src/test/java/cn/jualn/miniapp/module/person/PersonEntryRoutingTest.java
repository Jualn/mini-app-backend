package cn.jualn.miniapp.module.person;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.person.service.access.CurrentPersonAuthentication;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.facts.PersonIdentityFacts;

import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.web.ContextInterceptor;
import cn.jualn.miniapp.config.WebMvcConfig;
import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.jualn.miniapp.module.person.web.PersonNoStoreFilter;
import cn.jualn.miniapp.module.person.web.PersonProblemAdvice;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Shared entry routing only; real Sa/Redis and current capability proofs require runtime acceptance. */
class PersonEntryRoutingTest {
    @Test void missingCapabilityIs403WithoutLegacyAdminLoginOrOrdinaryUserFallback() throws Exception {
        try(var context=new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());context.register(Config.class);context.refresh();
            var tokens=context.getBean(AdminTokenService.class);when(tokens.requireAuthenticatedSession()).thenReturn(9L);
            var authentication = context.getBean(PersonAuthentication.class);
            var identityFacts = context.getBean(PersonIdentityFacts.class);
            when(identityFacts.stages(9)).thenThrow(PersonProblems.denied());
            var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(new PersonNoStoreFilter()).build();
            mvc.perform(get("/v1/admin/identity-stages")).andExpect(status().isForbidden()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.type").value("/problems/forbidden"));
            // The MVC entry authenticates once; controller hooks reuse the actor of this request.
            verify(tokens).requireAuthenticatedSession();
            verify(authentication, times(2)).actor();
            verify(identityFacts).stages(9);
            verify(tokens, never()).requireAdminAccess();
            verifyNoInteractions(context.getBean(UserAccountService.class));
        }
    }
    @Configuration @EnableWebMvc
    @Import({WebMvcConfig.class,ContextInterceptor.class,cn.jualn.miniapp.module.person.web.identity.PersonIdentityController.class,PersonProblemAdvice.class,GlobalExceptionHandler.class})
    static class Config {
        @Bean cn.jualn.miniapp.module.person.service.roster.RosterAccess roster(){return mock(cn.jualn.miniapp.module.person.service.roster.RosterAccess.class);}

        @Bean cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal audit() {return mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class);}
        @Bean AdminTokenService tokens() { return mock(AdminTokenService.class); }
        @Bean UserAccountService users() { return mock(UserAccountService.class); }
        @Bean cn.jualn.miniapp.module.person.service.facts.PersonOrganizations organizations() { return mock(cn.jualn.miniapp.module.person.service.facts.PersonOrganizations.class); }
        @Bean PersonIdentityFacts personIdentityFacts() { return mock(PersonIdentityFacts.class); }
        @Bean cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts personMembershipFacts() { return mock(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class); }
        @Bean cn.jualn.miniapp.module.person.service.facts.PersonScopeGovernance personScopeGovernance() { return mock(cn.jualn.miniapp.module.person.service.facts.PersonScopeGovernance.class); }
        @Bean cn.jualn.miniapp.module.person.service.facts.PersonFactDirectory personFactDirectory() { return mock(cn.jualn.miniapp.module.person.service.facts.PersonFactDirectory.class); }
        @Bean cn.jualn.miniapp.module.person.service.facts.RosterCompletenessGovernance rosterCompletenessGovernance() { return mock(cn.jualn.miniapp.module.person.service.facts.RosterCompletenessGovernance.class); }
        @Bean PersonAuthentication authentication(AdminTokenService tokens) {
            return spy(new CurrentPersonAuthentication(tokens, mock(TransactionalAuthorization.class)));
        }
    }
}
