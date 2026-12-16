package cn.jualn.miniapp.module.admin.system.service;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.LivenessState;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class AdminSystemQueries {
    private final CurrentAuthorization authorization;
    private final Environment environment;
    private final ApplicationAvailability applicationAvailability;
    private final AdminDependencyHealth dependencies;
    private final AdminRuntimeMetricsReader runtimeMetricsReader;

    public AdminSystemOverview getOverview() {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "SYSTEM", "system:read");

        OffsetDateTime checkedAt = OffsetDateTime.now(TimeConfig.BUSINESS_ZONE);
        var snapshot = dependencies.inspect(checkedAt);
        return AdminSystemOverview.builder()
                .environment(String.join(",", environment.getActiveProfiles()))
                .release(resolveRelease())
                .checkedAt(checkedAt)
                .health(applicationHealth(snapshot.coreAvailable()))
                .services(snapshot.services())
                .runtimeMetrics(runtimeMetricsReader.snapshot())
                .asyncRuntime(runtimeMetricsReader.asyncRuntime(environment.getProperty(
                        "async-processing.metrics.refresh-interval", Long.class, 30_000L)))
                .build();
    }

    private AdminSystemOverview.ApplicationHealth applicationHealth(boolean coreAvailable) {
        boolean live = applicationAvailability.getLivenessState() == LivenessState.CORRECT;
        boolean ready = applicationAvailability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC
                && coreAvailable;
        return AdminSystemOverview.ApplicationHealth.builder()
                .liveness(healthState(live,
                        "Spring 应用生命周期状态；依赖短暂失败不会触发进程重启"))
                .readiness(healthState(ready,
                        "接流量状态，并纳入当前核心依赖 MySQL 与 Redis"))
                .build();
    }

    private AdminSystemOverview.HealthState healthState(boolean up, String description) {
        return AdminSystemOverview.HealthState.builder()
                .status(up ? "UP" : "DOWN")
                .statusLabel(up ? "正常" : "不可用")
                .description(description)
                .build();
    }

    private String resolveRelease() {
        String version = AdminSystemQueries.class.getPackage().getImplementationVersion();
        return StringUtils.hasText(version) ? version : "development";
    }
}
