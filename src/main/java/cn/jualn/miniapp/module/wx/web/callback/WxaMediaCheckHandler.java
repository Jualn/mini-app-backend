package cn.jualn.miniapp.module.wx.web.callback;

import cn.jualn.miniapp.module.audit.service.media.MediaAuditResults;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.jualn.miniapp.third.wx.config.WxProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@RequiredArgsConstructor
@Component("ma:event:wxa_media_check")
public class WxaMediaCheckHandler implements WxEventHandler {

    private final MediaAuditResults results;
    private final ObjectMapper json;
    private final WxProperties wxProperties;

    @Override
    public void handle(WxBaseMessage message) {
        if (!(message instanceof WxaMediaCheckMessage mediaCheckMessage)) {
            throw new IllegalArgumentException("wxa_media_check 回调类型不匹配");
        }
        if (!StringUtils.hasText(mediaCheckMessage.getAppId())
                || !mediaCheckMessage.getAppId().equals(wxProperties.getMa().getAppId())) {
            throw new IllegalArgumentException("wxa_media_check 回调账号不匹配");
        }
        if (results.accept(observation(mediaCheckMessage)) == MediaAuditResults.Outcome.UNRESOLVED) {
            throw new IllegalStateException("无法确认微信媒体审核回调归属或处理结果");
        }
    }

    private MediaAuditResults.Observation observation(WxaMediaCheckMessage message) {
        var overall = message.getResult();
        String firstDetailSuggestion = null;
        Integer label = overall == null ? null : overall.getLabel();
        boolean detailsSuccessful = true;
        boolean allDetailsPassed = true;
        if (message.getDetail() != null) {
            for (var detail : message.getDetail()) {
                if (detail == null) {
                    detailsSuccessful = false;
                    allDetailsPassed = false;
                    continue;
                }
                if (firstDetailSuggestion == null && StringUtils.hasText(detail.getSuggest())) {
                    firstDetailSuggestion = detail.getSuggest();
                }
                if (label == null) label = detail.getLabel();
                detailsSuccessful &= Integer.valueOf(0).equals(detail.getErrCode());
                allDetailsPassed &= "pass".equals(detail.getSuggest());
            }
        }
        return new MediaAuditResults.Observation(message.getTraceId(), overall == null ? null : overall.getSuggest(),
                firstDetailSuggestion, label, Integer.valueOf(0).equals(message.getErrCode()),
                detailsSuccessful, allDetailsPassed, evidence(message));
    }

    private String evidence(WxaMediaCheckMessage message) {
        try {
            return json.writeValueAsString(message);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("微信审核回调存证序列化失败", failure);
        }
    }
}
