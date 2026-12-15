package cn.jualn.miniapp.module.auth.controller;

import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.auth.service.LoginResult;
import cn.jualn.miniapp.module.auth.service.MobileWebLogin;
import cn.jualn.miniapp.module.auth.service.MobileWebInvitations;
import cn.jualn.miniapp.module.auth.web.login.LoginResponse;
import cn.jualn.miniapp.web.RequestPeer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MobileWebAuthController {
    private final MobileWebLogin login;

    public record Enroll(@NotBlank @Size(max = 100) String realName,
                         @Size(max = 100) String studentNumber,
                         @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{24,64}") String invitationCode) {}
    public record Bind(@NotBlank @Size(max = 256) String code,
                       @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{24,64}") String invitationCode) {}

    @PostMapping(MobileWebInvitations.ENROLL)
    public ResponseEntity<LegacySuccess<LoginResponse>> enroll(@Valid @RequestBody Enroll input, HttpServletRequest request) {
        return response(login.enroll(RequestPeer.address(request), input.invitationCode(),
                input.realName(), input.studentNumber()));
    }

    @PostMapping(MobileWebInvitations.BIND)
    public ResponseEntity<LegacySuccess<LoginResponse>> bind(@Valid @RequestBody Bind input, HttpServletRequest request) {
        return response(login.bind(RequestPeer.address(request), input.invitationCode(), input.code()));
    }

    private static ResponseEntity<LegacySuccess<LoginResponse>> response(LoginResult result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(LegacySuccess.of(LoginResponse.from(result)));
    }
}
