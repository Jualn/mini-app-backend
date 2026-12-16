package cn.jualn.miniapp.module.auth.web.login;

import cn.jualn.miniapp.module.auth.service.login.LoginResult;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public final class LoginResponse {
    private final String token;
    private final UserInfo userInfo;

    public record UserInfo(Long id, String nickname, String avatarUrl) {}

    public static LoginResponse from(LoginResult result) {
        var account = result.getAccount();
        return new LoginResponse(result.getToken(), new UserInfo(account.id(), account.nickname(), account.avatarUrl()));
    }
}
