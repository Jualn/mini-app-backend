package cn.jualn.miniapp.module.auth.service;

/** Ordinary session boundary. Admin token issuance is intentionally separate. */
public interface AuthService {
    String CHANNEL = "session_channel";
    String MOBILE_WEB = "mobile_web";
    String MOBILE_INVITATION = "mobile_invitation";

    LoginResult login(String code);

    String startSession(long userId, String mobileInvitationHash);

    void logout();
}
