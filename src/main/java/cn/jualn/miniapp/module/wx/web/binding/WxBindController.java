package cn.jualn.miniapp.module.wx.web.binding;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.wx.service.oauth.WxMpOauthService;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 小程序与服务号绑定接口。
 */
@Validated
@RestController
@RequestMapping("/v1/wx/bind")
@RequiredArgsConstructor
public class WxBindController {

    private final WxMpOauthService wxMpOauthService;

    public record BindUrlResponse(String url) {}

    @GetMapping("/oauth-url")
    public BindUrlResponse createBindOauthUrl() {
        String url = wxMpOauthService.buildBindOauthUrl(requireCurrentUserId());
        return new BindUrlResponse(url);
    }

    private Long requireCurrentUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }
}
