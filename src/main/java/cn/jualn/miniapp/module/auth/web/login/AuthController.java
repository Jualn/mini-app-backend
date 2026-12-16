package cn.jualn.miniapp.module.auth.web.login;

import cn.jualn.miniapp.module.auth.service.login.LoginAttemptLimiter;
import cn.jualn.miniapp.module.auth.service.login.MiniProgramLogin;
import cn.jualn.miniapp.module.auth.service.session.OrdinarySessions;
import cn.jualn.miniapp.web.RequestPeer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 认证入口控制器。
 * <p>
 * 对外提供小程序登录入口：接收 wx.login 的 code，返回 Sa-Token token。
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/auth")
public class AuthController {

    private final MiniProgramLogin miniProgram;
    private final OrdinarySessions sessions;
    private final LoginAttemptLimiter attempts;

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        sessions.logout();
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore()).build();
    }

    /**
     * 小程序登录入口。
     * Token仅从响应体交给客户端；后续仅接受Authorization: Bearer头。
     *
     * @param req 前端 wx.login 返回的一次性 code
     * @return Token 与登录人资料
     */
    @PostMapping({"", "/login"})
    public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        attempts.require(RequestPeer.address(request));
        return LoginResponse.from(miniProgram.login(req.getCode()));
    }
}
