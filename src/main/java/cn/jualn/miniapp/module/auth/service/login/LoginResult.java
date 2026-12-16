package cn.jualn.miniapp.module.auth.service.login;

import cn.jualn.miniapp.module.user.api.LoginAccount;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Issued session and the account facts used for this login. Avoid logging token contents. */
@Getter
@RequiredArgsConstructor
public final class LoginResult {
    private final String token;
    private final LoginAccount account;
}
