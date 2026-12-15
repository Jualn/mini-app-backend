package cn.jualn.miniapp.module.points.web;

import cn.jualn.miniapp.module.points.service.access.PointsHttpAccess;

import cn.jualn.miniapp.common.web.NoStoreFilter;
import org.springframework.stereotype.Component;

/** Also covers authentication/interceptor errors before ControllerAdvice can run. */
@Component
public class PointsNoStoreFilter extends NoStoreFilter {
    public PointsNoStoreFilter() {
        super(path -> path.startsWith("/v1/users/me/points/") || path.startsWith("/v1/users/me/service-assignments")
                || PointsHttpAccess.resource(path), false);
    }
}
