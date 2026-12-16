package cn.jualn.miniapp.module.wx.web.callback;

public record WxCallbackRequest(
        String signature,
        String msgSignature,
        String timestamp,
        String nonce,
        String echostr,
        String encryptType
) {
}
