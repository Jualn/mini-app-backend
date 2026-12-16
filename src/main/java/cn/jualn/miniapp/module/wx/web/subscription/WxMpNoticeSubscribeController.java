package cn.jualn.miniapp.module.wx.web.subscription;

import cn.jualn.miniapp.third.wx.dto.WxMpSubscribeResultDTO;
import cn.jualn.miniapp.module.wx.notice.WxNotificationTemplateRegistry;
import cn.jualn.miniapp.module.wx.service.subscription.WxMpNoticeSubscribeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 服务号通知订阅入口结果接口。
 */
@RestController
@RequestMapping("/third/wx/mp-notice-subscribe")
@RequiredArgsConstructor
public class WxMpNoticeSubscribeController {

    private final WxMpNoticeSubscribeService subscriptions;
    private final WxNotificationTemplateRegistry templates;

    public record TemplateResponse(String type, String name, String templateId) {}

    /**
     * H5 wx-open-subscribe 回传结果。
     */
    @PostMapping("/result")
    public void result(@RequestBody WxMpSubscribeResultDTO dto) {
        // Provider detail/error remain wire-only; they are not proof of delivery permission.
        subscriptions.recordResult(dto == null ? null : dto.getState(), dto == null ? null : dto.getSuccess());
    }

    /**
     * 获取 H5 订阅页可展示的服务号通知模板。
     */
    @GetMapping("/templates")
    public List<TemplateResponse> templates() {
        return templates.listSubscribeVisibleTemplates().stream()
                .map(template -> new TemplateResponse(template.type(), template.name(), template.templateId()))
                .toList();
    }
}
