package cn.jualn.miniapp.module.wx.web.binding;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.wx.service.binding.WxBindService;
import cn.jualn.miniapp.module.wx.service.oauth.WxMpOauthService;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * 小程序与服务号绑定接口。
 */
@Validated
@RestController
@RequestMapping("/v1/wx/bind")
@RequiredArgsConstructor
public class WxBindController {

    private final WxBindService wxBindService;
    private final WxMpOauthService wxMpOauthService;

    public record BindQrResponse(String scene, String ticket, String qrUrl, LocalDateTime expireAt) {}
    public record BindUrlResponse(String url) {}
    public record BindStatusResponse(boolean bound, boolean mpBind) {}

    @GetMapping("/qrcode")
    public LegacySuccess<BindQrResponse> createBindQr() {
        var qr = wxBindService.createBindQr(requireCurrentUserId());
        return LegacySuccess.of(new BindQrResponse(qr.getScene(), qr.getTicket(), qr.getQrUrl(), qr.getExpireAt()));
    }

    @GetMapping("/oauth-url")
    public BindUrlResponse createBindOauthUrl() {
        String url = wxMpOauthService.buildBindOauthUrl(requireCurrentUserId());
        return new BindUrlResponse(url);
    }

    @GetMapping("/status")
    public LegacySuccess<BindStatusResponse> bindStatus() {
        boolean bound = wxBindService.isBound(requireCurrentUserId());
        // Both names are part of the existing client response.
        return LegacySuccess.of(new BindStatusResponse(bound, bound));
    }

    private Long requireCurrentUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }
}
