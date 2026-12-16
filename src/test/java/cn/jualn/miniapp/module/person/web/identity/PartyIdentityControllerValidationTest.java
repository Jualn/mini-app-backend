package cn.jualn.miniapp.module.person.web.identity;

import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;
import cn.jualn.miniapp.module.person.service.binding.ManagedPersonBindingService;
import cn.jualn.miniapp.module.person.service.binding.PartyIdentityClaims;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.roster.RosterApplicationThrottle;
import cn.jualn.miniapp.module.person.service.support.PersonnelJournal;
import cn.jualn.miniapp.module.person.web.qualification.QualificationProblemAdvice;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PartyIdentityControllerValidationTest {
    @Test
    void nullAndMissingNameReturnContractViolationsBeforeReadingPersonFacts() throws Exception {
        var mapper = mock(QualificationMapper.class);
        var facts = mock(PersonMapper.class);
        var readers = mock(PersonFactReaders.class);
        var managed = mock(ManagedPersonMapper.class);
        var claims = new PartyIdentityClaims(mapper, facts, readers, mock(TransactionalAuthorization.class),
                mock(PersonnelJournal.class), mock(PersonCatalog.class), managed,
                mock(ManagedPersonIdentifierService.class), mock(ManagedPersonBindingService.class));
        var controller = new PartyIdentityController(claims, mock(UserAccountService.class),
                mock(RosterApplicationThrottle.class));
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new QualificationProblemAdvice()).build();

        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            assertInvalid(mvc, "null", "/body");
            assertInvalid(mvc, "{\"studentNumber\":\"123\"}", "/realName");
        }
        verifyNoInteractions(mapper, facts, readers, managed);
    }

    private static void assertInvalid(MockMvc mvc, String body, String pointer) throws Exception {
        mvc.perform(post("/v1/users/me/party-identity-applications")
                        .header("Idempotency-Key", "identity-claim-validation")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.errors[0].in").value("body"))
                .andExpect(jsonPath("$.errors[0].pointer").value(pointer))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
    }
}
