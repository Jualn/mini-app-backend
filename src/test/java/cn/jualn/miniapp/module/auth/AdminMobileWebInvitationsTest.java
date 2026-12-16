package cn.jualn.miniapp.module.auth;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.auth.service.invitation.AdminMobileWebInvitations;
import cn.jualn.miniapp.module.auth.service.invitation.MobileWebInvitations;
import cn.jualn.miniapp.module.authorization.model.RbacModels.*;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.person.service.binding.ManagedPersonBindingService;
import cn.jualn.miniapp.module.person.service.binding.MobileInvitationPersonReader;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.identity.LoginAccounts;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminMobileWebInvitationsTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final RbacAuthorizationReader auth = mock(RbacAuthorizationReader.class);
    private final MobileInvitationPersonReader people = mock(MobileInvitationPersonReader.class);
    private final LoginAccounts identities = mock(LoginAccounts.class);
    private final AdminAuditJournal audit = mock(AdminAuditJournal.class);
    private final AdminMobileWebInvitations service = new AdminMobileWebInvitations(jdbc, auth, people,
            mock(ManagedPersonBindingService.class), identities, mock(UserAccountService.class), audit);

    @Test
    void rootCanIssueBindingOnlyWithOnlyTheHashPersistedAndCanRevokeIt() throws Exception {
        when(auth.read(1L)).thenReturn(decision(List.of(new Grant("root", "ROOT", "AUTHORIZATION", "GLOBAL",
                List.of("authorization:root-manage", "authorization:assignment-manage"), null))));
        when(people.lockProfile("person")).thenReturn(true);
        when(people.current("person")).thenReturn(new MobileInvitationPersonReader.Person(true, false, 42L, true, false));
        var row = mock(ResultSet.class);
        when(row.getString("purpose")).thenReturn("BIND_ONLY");
        when(row.getString("user_id")).thenReturn("42");
        when(row.getString("invitation_status")).thenReturn("ACTIVE");
        when(row.getObject("expires_at", LocalDateTime.class)).thenReturn(LocalDateTime.of(2026, 12, 31, 0, 0));
        when(jdbc.query(contains("FROM mobile_web_invitation"), org.mockito.ArgumentMatchers.<RowMapper<AdminMobileWebInvitations.Status>>any(), eq("person")))
                .thenReturn(List.of(), List.of()).thenAnswer(call -> List.of(((RowMapper<?>) call.getArgument(1)).mapRow(row, 0)));

        var issued = service.issue(1, "person", AdminMobileWebInvitations.Purpose.BIND_ONLY, 30, null);
        assertTrue(issued.invitationCode().matches("[A-Za-z0-9_-]{32}"));
        assertEquals("42", issued.status().userId());
        verify(jdbc).update(contains("INSERT INTO mobile_web_invitation"), eq("person"),
                eq(MobileWebInvitations.hash(issued.invitationCode())), eq("BIND_ONLY"), eq(42L), eq(30));
        verifyNoInteractions(identities);

        service.revoke(1, "person");
        verify(jdbc).update(contains("SET revoked_at"), eq("person"));
        verify(audit).operation(anyString(), eq(1L), eq("revokeAdminMobileWebInvitation"), eq("PERSON"), eq("person"), any());
    }

    @Test
    void ordinaryAdministratorCannotAccessTheInvitationStore() {
        when(auth.read(1L)).thenReturn(decision(List.of(new Grant("delegated", "PERSON_MANAGE", "PERSON", "GLOBAL",
                List.of("person:read"), null))));
        assertThrows(ContractProblemException.class, () -> service.status(1, "person"));
        verifyNoInteractions(jdbc, people);
    }

    private static Decision decision(List<Grant> grants) {
        return new Decision(1L, Source.ASSIGNMENT, "version", "catalog", LocalDateTime.of(2026, 12, 4, 0, 0), true, grants);
    }
}
