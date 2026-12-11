package cn.jualn.miniapp.module.auth.controller;

import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.auth.dto.LoginRequest;
import cn.jualn.miniapp.module.auth.service.LoginAttemptLimiter;
import cn.jualn.miniapp.module.auth.vo.LoginVO;
import cn.jualn.miniapp.module.auth.service.AuthService;
import cn.jualn.miniapp.web.RequestPeer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 认证入口控制器。
 * <p>
 * 对外提供小程序登录入口：接收 wx.login 的 code，返回 Sa-Token token。
 */
@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final LoginAttemptLimiter attempts;

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        authService.logout();
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore()).build();
    }

    /**
     * 小程序登录入口。
     * Token仅从响应体交给客户端；后续仅接受Authorization: Bearer头。
     *
     * @param req 前端 wx.login 返回的一次性 code
     * @return loginRespVO token对象
     */
    @PostMapping({"", "/login"})
    public LegacySuccess<LoginVO> login(@Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        attempts.require(RequestPeer.address(request));
        return LegacySuccess.of(authService.login(req.getCode()));
    }
}
