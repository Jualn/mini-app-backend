package cn.jualn.miniapp.module.wx.web.oauth;

import lombok.Builder;
import lombok.Data;

/**
 * H5 页面初始化微信 JS-SDK 所需配置。
 */
@Data
@Builder
public class WxJsSdkConfigResponse {

    private String appId;

    private Long timestamp;

    private String nonceStr;

    private String signature;
}