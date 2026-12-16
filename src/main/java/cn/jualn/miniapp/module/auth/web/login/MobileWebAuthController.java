package cn.jualn.miniapp.module.auth.web.login;

import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.auth.service.login.LoginResult;
import cn.jualn.miniapp.module.auth.service.login.MobileWebLogin;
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
    public static final String ENROLL = "/v1/auth/mobile-web/enroll";
    public static final String BIND = "/v1/auth/mobile-web/wechat-binding";

    private final MobileWebLogin login;

    public record EnrollRequest(@NotBlank @Size(max = 100) String realName,
                                @Size(max = 100) String studentNumber,
                                @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{24,64}") String invitationCode) {}
    public record BindRequest(@NotBlank @Size(max = 256) String code,
                              @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{24,64}") String invitationCode) {}

    @PostMapping(ENROLL)
    public ResponseEntity<LegacySuccess<LoginResponse>> enroll(@Valid @RequestBody EnrollRequest input, HttpServletRequest request) {
        return response(login.enroll(RequestPeer.address(request), input.invitationCode(),
                input.realName(), input.studentNumber()));
    }

    @PostMapping(BIND)
    public ResponseEntity<LegacySuccess<LoginResponse>> bind(@Valid @RequestBody BindRequest input, HttpServletRequest request) {
        return response(login.bind(RequestPeer.address(request), input.invitationCode(), input.code()));
    }

    private static ResponseEntity<LegacySuccess<LoginResponse>> response(LoginResult result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(LegacySuccess.of(LoginResponse.from(result)));
    }
}
