package cn.jualn.miniapp.third.wx.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;

/** 小程序码接口可能返回错误 JSON 或图片，响应体不得进入日志。 */
record MiniCodeResponse(MediaType contentType, byte[] body) {
    @Override
    public String toString() {
        return "MiniCodeResponse[body redacted]";
    }

    byte[] normalizedPng() {
        return MiniCodeImage.normalize(body);
    }

    Integer errorCode() {
        if (body.length == 0 || body.length > 2 * 1024 * 1024) throw new IllegalStateException("Invalid WeChat code body size");
        if (MediaType.APPLICATION_JSON.isCompatibleWith(contentType) || body[0] == '{') {
            try {
                var json = new ObjectMapper().readTree(body);
                if (!json.has("errcode") || !json.get("errcode").canConvertToInt()) throw new IllegalStateException("Invalid WeChat JSON response");
                return json.get("errcode").intValue();
            } catch (java.io.IOException e) { throw new IllegalStateException("Invalid WeChat JSON response"); }
        }
        if (!MediaType.IMAGE_PNG.isCompatibleWith(contentType)
                && !MediaType.IMAGE_JPEG.isCompatibleWith(contentType)
                && !MediaType.APPLICATION_OCTET_STREAM.isCompatibleWith(contentType)) {
            throw new IllegalStateException("Unsupported WeChat code media type");
        }
        return null;
    }
}
