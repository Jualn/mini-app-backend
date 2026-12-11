package cn.jualn.miniapp.module.auth.controller;

import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.auth.service.AuthService;
import cn.jualn.miniapp.module.auth.service.LoginAttemptLimiter;
import cn.jualn.miniapp.module.auth.service.MobileWebInvitations;
import cn.jualn.miniapp.module.auth.vo.LoginVO;
import cn.jualn.miniapp.third.wx.client.WxClient;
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
    private final AuthService auth;
    private final MobileWebInvitations invitations;
    private final LoginAttemptLimiter limiter;
    private final WxClient wechat;

    public record Enroll(@NotBlank @Size(max = 100) String realName,
                         @Size(max = 100) String studentNumber,
                         @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{24,64}") String invitationCode) {}
    public record Bind(@NotBlank @Size(max = 256) String code,
                       @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{24,64}") String invitationCode) {}

    @PostMapping(MobileWebInvitations.ENROLL)
    public ResponseEntity<LegacySuccess<LoginVO>> enroll(@Valid @RequestBody Enroll input, HttpServletRequest request) {
        invitations.requireEnrollmentEnabled();
        limiter.require(RequestPeer.address(request));
        var user = invitations.enroll(input.invitationCode(), input.realName(), input.studentNumber());
        return response(LoginVO.builder().token(auth.startSession(user.getId(), MobileWebInvitations.hash(input.invitationCode())))
                .userInfo(user).build());
    }

    @PostMapping(MobileWebInvitations.BIND)
    public ResponseEntity<LegacySuccess<LoginVO>> bind(@Valid @RequestBody Bind input, HttpServletRequest request) {
        invitations.requireBindingEnabled();
        limiter.require(RequestPeer.address(request));
        var openid = wechat.getMiniSession(input.code()).getOpenid();
        var user = invitations.bind(input.invitationCode(), openid);
        return response(LoginVO.builder().token(auth.startSession(user.getId(), null)).userInfo(user).build());
    }

    private static ResponseEntity<LegacySuccess<LoginVO>> response(LoginVO token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(LegacySuccess.of(token));
    }
}
