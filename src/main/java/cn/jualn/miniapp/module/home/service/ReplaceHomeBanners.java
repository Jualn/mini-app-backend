package cn.jualn.miniapp.module.home.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.home.model.HomeContent.Type;

import java.util.List;

/** Ordered configuration, with already parsed identifiers. */
public record ReplaceHomeBanners(List<Item> items) {
    public ReplaceHomeBanners {
        items = List.copyOf(items);
    }

    public record Item(Type targetType, long targetId, boolean enabled, String titleOverride, Long coverAttachmentId) {}

    public static ContractProblemException invalid(String pointer, String code) {
        return ContractProblemException.validation(new ContractProblemException.Violation(
                "body", pointer, code, "Invalid home banner configuration"));
    }
}
