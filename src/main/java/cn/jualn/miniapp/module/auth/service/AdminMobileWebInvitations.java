package cn.jualn.miniapp.module.auth.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.authorization.service.RbacAuthorizationReader;
import cn.jualn.miniapp.module.person.bo.PersonnelAccountBO.BindingChange;
import cn.jualn.miniapp.module.person.service.binding.ManagedPersonBindingService;
import cn.jualn.miniapp.module.person.service.binding.MobileInvitationPersonReader;
import cn.jualn.miniapp.module.user.service.UserAccountService;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminMobileWebInvitations {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String FIELDS = """
            SELECT purpose,user_id,expires_at,CASE WHEN completed_at IS NOT NULL THEN 'COMPLETED'
                WHEN revoked_at IS NOT NULL THEN 'REVOKED' WHEN expires_at<=UTC_TIMESTAMP(6) THEN 'EXPIRED'
                ELSE 'ACTIVE' END AS invitation_status
            FROM mobile_web_invitation WHERE person_id=?
            """;
    private final JdbcTemplate jdbc;
    private final RbacAuthorizationReader authorization;
    private final MobileInvitationPersonReader people;
    private final ManagedPersonBindingService bindings;
    private final UserWechatIdentityService identities;
    private final UserAccountService accounts;
    private final AdminAuditJournal audit;

    public enum Purpose { PARTY_WEB, MENTOR_WEB, BIND_ONLY }
    public record MentorConfirmation(String verificationReference, String reason) {}
    public record Status(String personId, Purpose purpose, String status, String userId, String expiresAt) {}
    public record Issued(Status status, String invitationCode) {}

    public Status status(long actor, String personId) {
        requireRoot(actor);
        if (people.current(personId) == null) throw missing();
        return invitation(personId, false);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Issued issue(long actor, String personId, Purpose purpose, int validityDays, MentorConfirmation confirmation) {
        requireRoot(actor);
        var current = lock(personId);
        if ("COMPLETED".equals(current.status())) throw unavailable();
        var person = people.current(personId);
        if (person == null || !person.active()) throw unavailable();
        if (confirmation != null && purpose != Purpose.MENTOR_WEB) throw unavailable();
        String event = UUID.randomUUID().toString();
        if (purpose == Purpose.MENTOR_WEB) {
            if (!person.mentor()) throw unavailable();
            if (person.userId() == null && confirmation != null) {
                var user = identities.createMobileAccount();
                bindings.associateInvitedMentor(actor, personId, new BindingChange("ASSOCIATE", user.getId().toString(),
                        confirmation.reason(), confirmation.verificationReference()), event);
                person = people.current(personId);
            }
            if (person == null || !person.confirmedBinding()) throw unavailable();
        }
        if (purpose == Purpose.BIND_ONLY && !person.trustedBinding()) throw unavailable();
        Long user = person.userId();
        if (user != null) {
            if (!person.trustedBinding()) throw unavailable();
            accounts.assertLoginAllowedInCurrentTransaction(user);
        }
        if (purpose == Purpose.PARTY_WEB && (user == null || current.purpose() != Purpose.PARTY_WEB
                || !user.toString().equals(current.userId()))) user = null;

        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String digest = MobileWebInvitations.hash(code);
        requireRoot(actor);
        if ("NONE".equals(current.status())) {
            jdbc.update("""
                    INSERT INTO mobile_web_invitation(person_id,code_hash,purpose,user_id,expires_at)
                    VALUES (?,?,?,?,TIMESTAMPADD(DAY,?,UTC_TIMESTAMP(6)))
                    """, personId, digest, purpose.name(), user, validityDays);
        } else {
            jdbc.update("""
                    UPDATE mobile_web_invitation SET code_hash=?,purpose=?,user_id=?,
                      expires_at=TIMESTAMPADD(DAY,?,UTC_TIMESTAMP(6)),revoked_at=NULL WHERE person_id=?
                    """, digest, purpose.name(), user, validityDays, personId);
        }
        audit.operation(event, actor, "issueAdminMobileWebInvitation", "PERSON", personId, LocalDateTime.now(ZoneOffset.UTC));
        return new Issued(invitation(personId, false), code);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void revoke(long actor, String personId) {
        requireRoot(actor);
        var current = lock(personId);
        if ("COMPLETED".equals(current.status())) throw unavailable();
        if ("NONE".equals(current.status()) || "REVOKED".equals(current.status())) return;
        requireRoot(actor);
        jdbc.update("UPDATE mobile_web_invitation SET revoked_at=UTC_TIMESTAMP(6) WHERE person_id=?", personId);
        audit.operation(UUID.randomUUID().toString(), actor, "revokeAdminMobileWebInvitation", "PERSON", personId,
                LocalDateTime.now(ZoneOffset.UTC));
    }

    private Status lock(String personId) {
        // Serialize first issuance on the Person before taking the invitation key's gap lock.
        if ("NONE".equals(invitation(personId, false).status()) && !people.lockProfile(personId)) throw missing();
        return invitation(personId, true);
    }

    private Status invitation(String personId, boolean lock) {
        return jdbc.query(lock ? FIELDS + " FOR UPDATE" : FIELDS, (row, index) -> new Status(personId,
                Purpose.valueOf(row.getString("purpose")), row.getString("invitation_status"), row.getString("user_id"),
                row.getObject("expires_at", LocalDateTime.class).atOffset(ZoneOffset.UTC).toString()), personId)
                .stream().findFirst().orElseGet(() -> new Status(personId, null, "NONE", null, null));
    }

    private void requireRoot(long actor) {
        var decision = authorization.read(actor);
        if (!decision.accountEligible() || decision.source() != Source.ASSIGNMENT || decision.grants().stream().noneMatch(grant ->
                "ROOT".equals(grant.roleCode()) && grant.allows("authorization:root-manage", "AUTHORIZATION")
                        && grant.allows("authorization:assignment-manage", "AUTHORIZATION"))) {
            throw new ContractProblemException(HttpStatus.FORBIDDEN, "/problems/forbidden", "Invitation administration requires ROOT");
        }
    }

    private static ContractProblemException unavailable() {
        return ContractProblemException.conflict("mobile-invitation-invalid", "Person or account is not available for this invitation");
    }

    private static ContractProblemException missing() {
        return new ContractProblemException(HttpStatus.NOT_FOUND, "/problems/not-found", "Person not found");
    }
}
