package cn.jualn.miniapp.module.home.service.banner;

import cn.jualn.miniapp.module.home.model.BannerTarget;

import java.util.List;

public record BannerOptionPage(List<Option> items, int page, int pageSize, long totalItems) {
    public record Option(BannerTarget target, String title) {}
}
