package cn.jualn.miniapp.module.home.web;

import cn.jualn.miniapp.module.home.service.banner.BannerOptionPage;

import java.math.BigInteger;
import java.util.List;

public record HomeBannerOptionsResponse(List<Option> items, int page, int pageSize, BigInteger totalItems) {
    public record Option(BannerTargetResponse target, String title) {}

    static HomeBannerOptionsResponse from(BannerOptionPage page) {
        // The platform serializes long IDs as strings; this total must remain a JSON number.
        return new HomeBannerOptionsResponse(page.items().stream()
                .map(option -> new Option(BannerTargetResponse.from(option.target()), option.title())).toList(),
                page.page(), page.pageSize(), BigInteger.valueOf(page.totalItems()));
    }
}
