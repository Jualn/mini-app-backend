package cn.jualn.miniapp.module.wx.notice.delivery;

import cn.jualn.miniapp.module.notify.channel.NotificationChannelAdapter;
import cn.jualn.miniapp.module.wx.notice.WxNotificationTemplateRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class WxNotificationChannelConfiguration {
    @Bean
    NotificationChannelAdapter officialAccountNotificationChannel(WxMpNoticeSendService sender, ObjectMapper json, WxNotificationTemplateRegistry registry) {
        return new WxNotificationChannelAdapter(WxMpNoticeSendService.CHANNEL, sender, sender::isDeliveryAvailable, json, registry);
    }

    @Bean
    NotificationChannelAdapter miniProgramNotificationChannel(WxMiniNoticeSendService sender, ObjectMapper json, WxNotificationTemplateRegistry registry) {
        return new WxNotificationChannelAdapter(WxMiniNoticeSendService.CHANNEL, sender, sender::isTemplateConfigured, json, registry);
    }
}
