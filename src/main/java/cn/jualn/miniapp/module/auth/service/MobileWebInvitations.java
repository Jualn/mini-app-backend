package cn.jualn.miniapp.module.auth.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.service.roster.PartyRosterService;
import cn.jualn.miniapp.module.person.service.qualification.MentorManagementService;
import cn.jualn.miniapp.module.person.bo.QualificationBO;
import cn.jualn.miniapp.module.user.dto.inner.UserInfoDTO;
import cn.jualn.miniapp.module.user.service.UserAccountService;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class MobileWebInvitations {
    public static final String ENROLL = "/v1/auth/mobile-web/enroll";
    public static final String BIND = "/v1/auth/mobile-web/wechat-binding";

    private final JdbcTemplate jdbc;
    private final PartyRosterService roster;
    private final MentorManagementService mentors;
    private final UserWechatIdentityService identities;
    private final UserAccountService accounts;

    @Value("${app.mobile-web.enabled:false}")
    private boolean enabled;
    @Value("${app.mobile-web.binding-enabled:false}")
    private boolean bindingEnabled;

    public boolean enabled() {
        return enabled;
    }

    public void requireEnrollmentEnabled() {
        if (!enabled) throw closed();
    }

    public void requireActiveSession(long userId, String invitationHash) {
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM mobile_web_invitation
                WHERE user_id=? AND code_hash=? AND purpose IN ('PARTY_WEB', 'MENTOR_WEB')
                  AND expires_at>UTC_TIMESTAMP(6) AND completed_at IS NULL AND revoked_at IS NULL
                """, Long.class, userId, invitationHash);
        if (count == null || count != 1)
            throw new ContractProblemException(HttpStatus.UNAUTHORIZED, "/problems/unauthorized", "Web session closed");
    }

    public void requireBindingEnabled() {
        if (!bindingEnabled) throw closed();
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public UserInfoDTO enroll(String invitationCode, String realName, String studentNumber) {
        requireEnrollmentEnabled();
        String hash = hash(invitationCode);
        var invitation = lock(hash);
        if ("MENTOR_WEB".equals(invitation.purpose())) {
            Long userId = invitation.user();
            if (userId == null || !mentors.matchesInvitedAccount(invitation.person(), userId, realName.strip())) throw invalid();
            roster.requireInvitedAccount(invitation.person(), userId);
            accounts.assertLoginAllowed(userId);
            return identities.mobileAccount(userId);
        }
        if (!"PARTY_WEB".equals(invitation.purpose())) throw invalid();
        if (studentNumber == null || studentNumber.isBlank()) throw invalid();
        var input = new QualificationBO.Apply(realName, studentNumber);
        Long userId = roster.invitedAccount(invitation.person(), input);
        if (invitation.user() != null && !invitation.user().equals(userId)) throw invalid();
        if (userId == null) {
            userId = identities.createMobileAccount().getId();
            // The roster application establishes the binding under an exclusive Person read context.
            var application = roster.apply(userId, input, hash).value();
            if (!invitation.person().equals(application.personId())) throw invalid();
        } else {
            roster.requireInvitedAccount(invitation.person(), userId);
        }
        accounts.assertLoginAllowedInCurrentTransaction(userId);
        if (invitation.user() == null) {
            jdbc.update("UPDATE mobile_web_invitation SET user_id=? WHERE code_hash=?", userId, hash);
        }
        return identities.mobileAccount(userId);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public UserInfoDTO bind(String invitationCode, String wechatOpenid) {
        requireBindingEnabled();
        String hash = hash(invitationCode);
        var invitation = lock(hash);
        if (invitation.user() == null || wechatOpenid == null || wechatOpenid.isBlank()) throw invalid();
        roster.requireInvitedAccount(invitation.person(), invitation.user());
        accounts.assertLoginAllowedInCurrentTransaction(invitation.user());
        if (jdbc.queryForObject("SELECT id FROM user_profile WHERE id=? AND deleted_at IS NULL FOR UPDATE",
                Long.class, invitation.user()) == null) throw invalid();
        jdbc.update("""
                INSERT INTO mobile_web_wechat_handoff(user_id,person_id,previous_openid,applied_openid,applied_at)
                SELECT id,?,openid,?,UTC_TIMESTAMP(6) FROM user_profile WHERE id=? AND deleted_at IS NULL
                """, invitation.person(), wechatOpenid, invitation.user());
        identities.replaceMiniOpenid(invitation.user(), wechatOpenid);
        jdbc.update("UPDATE mobile_web_invitation SET completed_at=UTC_TIMESTAMP(6) WHERE code_hash=?", hash);
        return identities.mobileAccount(invitation.user());
    }

    private record Invitation(String person, Long user, String purpose) {}

    private Invitation lock(String hash) {
        return jdbc.query("""
                SELECT person_id,user_id,purpose FROM mobile_web_invitation
                WHERE code_hash=? AND expires_at>UTC_TIMESTAMP(6) AND completed_at IS NULL AND revoked_at IS NULL
                FOR UPDATE
                """, (rs, row) -> new Invitation(rs.getString("person_id"), rs.getObject("user_id", Long.class),
                        rs.getString("purpose")), hash)
                .stream().findFirst().orElseThrow(MobileWebInvitations::invalid);
    }

    public static String hash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static ContractProblemException invalid() {
        return ContractProblemException.conflict("mobile-invitation-invalid", "Invitation invalid or unavailable");
    }

    private static ContractProblemException closed() {
        return new ContractProblemException(HttpStatus.NOT_FOUND, "/problems/not-found", "Invitation entry closed");
    }
}
