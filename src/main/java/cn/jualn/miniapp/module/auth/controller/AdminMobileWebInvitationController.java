package cn.jualn.miniapp.module.auth.controller;

import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.jualn.miniapp.module.auth.service.AdminMobileWebInvitations;
import cn.jualn.miniapp.module.auth.service.AdminMobileWebInvitations.Purpose;
import cn.jualn.miniapp.module.auth.service.AdminMobileWebInvitations.Status;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/mobile-web/invitations/{personId}")
public class AdminMobileWebInvitationController {
    private final AdminTokenService tokens;
    private final AdminMobileWebInvitations invitations;

    public record Confirmation(@NotBlank @Size(max = 256) String verificationReference,
                               @NotBlank @Size(max = 2000) String reason) {}
    public record Issue(@NotNull Purpose purpose, @Min(1) @Max(90) Integer validityDays,
                        @Valid Confirmation mentorConfirmation) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Invitation(String personId, Purpose purpose, String status, String userId, String expiresAt,
                             String invitationCode) {
        static Invitation from(Status status, String code) {
            return new Invitation(status.personId(), status.purpose(), status.status(), status.userId(),
                    status.expiresAt(), code);
        }
    }

    @GetMapping
    public ResponseEntity<Invitation> get(@PathVariable UUID personId) {
        long actor = tokens.requireAuthenticatedSession();
        return noStore(Invitation.from(invitations.status(actor, personId.toString()), null));
    }

    @PostMapping
    public ResponseEntity<Invitation> issue(@PathVariable UUID personId, @Valid @RequestBody Issue input) {
        long actor = tokens.requireAuthenticatedSession();
        var confirmed = input.mentorConfirmation();
        var issued = invitations.issue(actor, personId.toString(), input.purpose(),
                input.validityDays() == null ? 30 : input.validityDays(), confirmed == null ? null :
                        new AdminMobileWebInvitations.MentorConfirmation(confirmed.verificationReference(), confirmed.reason()));
        return noStore(Invitation.from(issued.status(), issued.invitationCode()));
    }

    @DeleteMapping
    public ResponseEntity<Void> revoke(@PathVariable UUID personId) {
        invitations.revoke(tokens.requireAuthenticatedSession(), personId.toString());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static ResponseEntity<Invitation> noStore(Invitation value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
