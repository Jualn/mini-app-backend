package cn.jualn.miniapp.module.home.web;

import cn.jualn.miniapp.module.home.service.banner.HomeBannerConfiguration;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record HomeBannerConfigurationResponse(List<Setting> items) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Setting(BannerTargetResponse target, boolean enabled, String titleOverride, String coverAttachmentId) {}

    static HomeBannerConfigurationResponse from(HomeBannerConfiguration configuration) {
        return new HomeBannerConfigurationResponse(configuration.items().stream()
                .map(item -> new Setting(BannerTargetResponse.from(item.target()), item.enabled(), item.titleOverride(),
                        item.coverAttachmentId() == null ? null : item.coverAttachmentId().toString()))
                .toList());
    }
}
