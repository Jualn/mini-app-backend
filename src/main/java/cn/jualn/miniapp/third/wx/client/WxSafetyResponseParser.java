package cn.jualn.miniapp.third.wx.client;

import cn.jualn.miniapp.third.wx.dto.WxApiResult;
import cn.jualn.miniapp.third.wx.dto.WxMediaCheckAsyncResponse;
import cn.jualn.miniapp.third.wx.dto.WxMsgSecCheckResponse;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;

/** Reads documented fields with their wire types and leaves other provider metadata unused. */
final class WxSafetyResponseParser {
    private WxSafetyResponseParser() {}

    static WxMsgSecCheckResponse textResponse(JsonNode body) {
        var response = new WxMsgSecCheckResponse();
        commonFields(response, body);
        response.setTraceId(text(body.path("trace_id")));
        JsonNode result = body.path("result");
        if (result.isObject()) {
            var aggregate = new WxMsgSecCheckResponse.ResultInfo();
            aggregate.setSuggest(text(result.path("suggest")));
            aggregate.setLabel(integer(result.path("label")));
            response.setResult(aggregate);
        }
        JsonNode detail = body.path("detail");
        if (detail.isArray()) {
            var details = new ArrayList<WxMsgSecCheckResponse.DetailInfo>();
            for (JsonNode entry : detail) {
                if (!entry.isObject()) continue;
                var item = new WxMsgSecCheckResponse.DetailInfo();
                item.setStrategy(text(entry.path("strategy")));
                item.setErrcode(integer(entry.path("errcode")));
                item.setSuggest(text(entry.path("suggest")));
                item.setLabel(integer(entry.path("label")));
                item.setProb(integer(entry.path("prob")));
                details.add(item);
            }
            response.setDetail(details);
        }
        return response;
    }

    static WxMediaCheckAsyncResponse mediaSubmission(JsonNode body) {
        var response = new WxMediaCheckAsyncResponse();
        commonFields(response, body);
        response.setTraceId(text(body.path("trace_id")));
        return response;
    }

    private static void commonFields(WxApiResult response, JsonNode body) {
        response.setErrcode(integer(body.path("errcode")));
        response.setErrmsg(text(body.path("errmsg")));
    }

    private static Integer integer(JsonNode field) {
        return field.isIntegralNumber() && field.canConvertToInt() ? field.intValue() : null;
    }

    private static String text(JsonNode field) {
        return field.isTextual() ? field.textValue() : null;
    }
}
