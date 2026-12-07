package cn.jualn.miniapp.module.auth;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.auth.service.MobileWebInvitations;
import cn.jualn.miniapp.module.person.bo.QualificationBO;
import cn.jualn.miniapp.module.person.service.roster.PartyRosterService;
import cn.jualn.miniapp.module.person.service.qualification.MentorManagementService;
import cn.jualn.miniapp.module.user.dto.inner.UserInfoDTO;
import cn.jualn.miniapp.module.user.service.UserAccountService;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.ResultSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MobileWebInvitationsTest {
    private static final String CODE = "sample-invitation-A2BCDE1234";
    private static final String PERSON = "person-id";
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PartyRosterService roster = mock(PartyRosterService.class);
    private final MentorManagementService mentors = mock(MentorManagementService.class);
    private final UserWechatIdentityService identities = mock(UserWechatIdentityService.class);
    private final UserAccountService accounts = mock(UserAccountService.class);
    private final MobileWebInvitations service = new MobileWebInvitations(jdbc, roster, mentors, identities, accounts);
    private final AtomicReference<Long> claimedId = new AtomicReference<>();
    private String purpose = "PARTY_WEB";

    @BeforeEach
    void configure() {
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "bindingEnabled", true);
        when(jdbc.query(contains("FOR UPDATE"), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), anyString()))
                .thenAnswer(invocation -> {
                    var row = mock(ResultSet.class);
                    when(row.getString("person_id")).thenReturn(PERSON);
                    when(row.getObject("user_id", Long.class)).thenReturn(claimedId.get());
                    when(row.getString("purpose")).thenReturn(purpose);
                    RowMapper<?> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(row, 0));
                });
        when(jdbc.update(startsWith("UPDATE mobile_web_invitation SET user_id"), anyLong(), anyString()))
                .thenAnswer(invocation -> {
                    claimedId.set(invocation.getArgument(1));
                    return 1;
                });
        var user = UserInfoDTO.builder().id(42L).nickname("体验用户").build();
        when(jdbc.queryForObject(contains("FROM user_profile WHERE id=?"), eq(Long.class), eq(42L))).thenReturn(42L);
        when(identities.createMobileAccount()).thenReturn(user);
        when(identities.mobileAccount(42)).thenReturn(user);
    }

    @Test
    void usesOneUserFromFirstClaimThroughWechatBinding() {
        when(roster.invitedAccount(eq(PERSON), any())).thenReturn(null, 42L);
        var application = mock(QualificationBO.Application.class);
        when(application.personId()).thenReturn(PERSON);
        when(roster.apply(eq(42L), any(), anyString()))
                .thenReturn(new QualificationBO.Resource<>(application, null, null, 201));
        assertEquals(42L, service.enroll(CODE, "姓名", "001").getId());
        assertEquals(42L, service.enroll(CODE, "姓名", "001").getId());
        assertEquals(42L, service.bind(CODE, "wechat-openid").getId());
        verify(identities).createMobileAccount();
        verify(roster).apply(eq(42L), any(), anyString());
        verify(roster, times(2)).requireInvitedAccount(PERSON, 42L);
        verify(identities).replaceMiniOpenid(42L, "wechat-openid");
        verify(jdbc).update(contains("INSERT INTO mobile_web_wechat_handoff"), eq(PERSON), eq("wechat-openid"), eq(42L));
        verify(jdbc).update(startsWith("UPDATE mobile_web_invitation SET completed_at"), anyString());
    }

    @Test
    void aConflictDoesNotConsumeTheInvitation() {
        claimedId.set(42L);
        doThrow(ContractProblemException.conflict("openid-already-linked", "conflict"))
                .when(identities).replaceMiniOpenid(42L, "another-account");
        assertThrows(ContractProblemException.class, () -> service.bind(CODE, "another-account"));
        verify(jdbc, never()).update(startsWith("UPDATE mobile_web_invitation SET completed_at"), anyString());
    }

    @Test
    void closingTheWebEntryKeepsTheBindingWindowIndependent() {
        ReflectionTestUtils.setField(service, "enabled", false);
        claimedId.set(42L);
        assertThrows(ContractProblemException.class, () -> service.enroll(CODE, "姓名", "001"));
        assertEquals(42L, service.bind(CODE, "wechat-openid").getId());
        verify(identities, never()).createMobileAccount();
    }

    @Test
    void bindingOnlyInvitationRejectsWebAccessAndReusesTheExistingUser() {
        purpose = "BIND_ONLY";
        claimedId.set(42L);
        assertThrows(ContractProblemException.class, () -> service.enroll(CODE, "姓名", "001"));
        verify(roster, never()).invitedAccount(anyString(), any());
        assertEquals(42L, service.bind(CODE, "wechat-openid").getId());
        verify(roster).requireInvitedAccount(PERSON, 42L);
        verify(identities, never()).createMobileAccount();
    }

    @Test
    void mentorUsesTheInvitedAdminConfirmedAccountWithoutAStudentNumber() {
        purpose = "MENTOR_WEB";
        claimedId.set(42L);
        when(mentors.matchesInvitedAccount(PERSON, 42L, "导师姓名")).thenReturn(true);
        assertThrows(ContractProblemException.class, () -> service.enroll(CODE, "另一个姓名", null));
        assertEquals(42L, service.enroll(CODE, "导师姓名", null).getId());
        verify(roster).requireInvitedAccount(PERSON, 42L);
        verify(identities, never()).createMobileAccount();
    }
}
