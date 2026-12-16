package cn.jualn.miniapp.module.home.web;

import cn.jualn.miniapp.module.home.model.BannerTarget;

public record BannerTargetResponse(BannerTarget.Type targetType, String targetId) {
    static BannerTargetResponse from(BannerTarget target) {
        return new BannerTargetResponse(target.type(), Long.toString(target.id()));
    }
}
