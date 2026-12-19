package cn.jualn.miniapp.third.wx.client;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.third.wx.dto.WxApiResult;
import org.springframework.web.util.UriComponentsBuilder;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

final class WxProtocol {
    private WxProtocol() {}

    // Treat dynamic values as opaque URI variables. Encoding only a concatenated query
    // would leave '&'/'=' able to inject parameters and braces able to act as templates.
    static URI wxUri(String endpoint, String... parameters) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(endpoint);
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < parameters.length; i += 2) {
            String variable = "value" + i;
            builder.queryParam(parameters[i], "{" + variable + "}");
            values.put(variable, parameters[i + 1]);
        }
        return builder.encode().buildAndExpand(values).toUri();
    }

    /**
     * 校验微信接口通用返回码。
     *
     * @param response    微信接口返回对象
     * @param errorPrefix 自定义错误前缀，用于拼接业务日志与异常文案
     * @param <T>         继承自 WxApiResult 的具体响应类型
     * @return 校验通过后的原始 response
     * @throws ContractProblemException 当响应为空或 errcode 非 0 时抛出
     */
    static <T extends WxApiResult> T assertWxSuccess(T response, String errorPrefix) {
        if (response == null) {
            throw ContractProblemException.externalServiceUnavailable(errorPrefix + "，微信返回为空");
        }
        if (!response.isSuccess()) {
            throw ContractProblemException.externalServiceUnavailable(
                    errorPrefix, String.valueOf(response.getErrcode()));
        }
        return response;
    }
}
