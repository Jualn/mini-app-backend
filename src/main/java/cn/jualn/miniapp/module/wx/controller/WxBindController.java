package cn.jualn.miniapp.module.wx.controller;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.wx.service.WxBindService;
import cn.jualn.miniapp.module.wx.service.WxMpOauthService;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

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

    @GetMapping("/qrcode")
    public LegacySuccess<WxBindService.BindQrInfo> createBindQr() {
        return LegacySuccess.of(wxBindService.createBindQr(requireCurrentUserId()));
    }

    @GetMapping("/oauth-url")
    public LegacySuccess<Map<String, String>> createBindOauthUrl() {
        String url = wxMpOauthService.buildBindOauthUrl(requireCurrentUserId());
        return LegacySuccess.of(Map.of("url", url));
    }

    @GetMapping("/status")
    public LegacySuccess<Map<String, Object>> bindStatus() {
        return LegacySuccess.of(wxMpOauthService.getBindStatus(requireCurrentUserId()));
    }

    private Long requireCurrentUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }
}
