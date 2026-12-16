package cn.jualn.miniapp.module.home.service.banner;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.home.model.BannerTarget;

import java.util.List;

/** The entire ordered configuration, including disabled and currently unavailable targets. */
public record HomeBannerConfiguration(List<Item> items) {
    public HomeBannerConfiguration {
        items = List.copyOf(items);
    }

    public record Item(BannerTarget target, boolean enabled, String titleOverride, Long coverAttachmentId) {}

    public static ContractProblemException invalid(String pointer, String code) {
        return ContractProblemException.validation(new ContractProblemException.Violation(
                "body", pointer, code, "Invalid home banner configuration"));
    }
}
