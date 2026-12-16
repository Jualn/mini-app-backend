package cn.jualn.miniapp.module.admin.system.service;

import java.sql.Connection;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Only MySQL and Redis are probed. COS and WeChat are configuration checks, not remote requests. */
@Component
@RequiredArgsConstructor
class AdminDependencyHealth {
    private final DataSource dataSource;
    private final RedisConnectionFactory redisConnectionFactory;
    private final Environment environment;

    record Snapshot(List<AdminSystemOverview.ServiceHealth> services, boolean coreAvailable) {}

    Snapshot inspect(OffsetDateTime checkedAt) {
        List<AdminSystemOverview.ServiceHealth> services = new ArrayList<>();
        services.add(healthy(
                "admin-api",
                "管理端 API",
                "当前请求已通过管理端认证与权限校验",
                0L,
                checkedAt));
        AdminSystemOverview.ServiceHealth mysql = checkMySql(checkedAt);
        AdminSystemOverview.ServiceHealth redis = checkRedis(checkedAt);
        services.add(mysql);
        services.add(redis);
        services.add(configurationState(
                "cos",
                "腾讯云 COS",
                "对象存储仅检查必要配置，不主动访问外部服务",
                checkedAt,
                "cos.bucket",
                "cos.region",
                "cos.public-url-prefix"));
        services.add(configurationState(
                "wechat",
                "微信开放能力",
                "微信 AppID 仅做配置检查，不代表接口调用可用",
                checkedAt,
                "wx.ma.app-id"));

        return new Snapshot(services, isHealthy(mysql) && isHealthy(redis));
    }

    private boolean isHealthy(AdminSystemOverview.ServiceHealth service) {
        return "healthy".equals(service.getStatus());
    }

    private AdminSystemOverview.ServiceHealth checkMySql(OffsetDateTime checkedAt) {
        long startedAt = System.nanoTime();
        try (Connection connection = dataSource.getConnection()) {
            boolean valid = connection.isValid(2);
            return valid
                    ? healthy("mysql", "MySQL", "核心业务数据事实来源", elapsedMs(startedAt), checkedAt)
                    : degraded("mysql", "MySQL", "连接校验未通过", elapsedMs(startedAt), checkedAt);
        } catch (Exception ignored) {
            return degraded("mysql", "MySQL", "连接探测失败", elapsedMs(startedAt), checkedAt);
        }
    }

    private AdminSystemOverview.ServiceHealth checkRedis(OffsetDateTime checkedAt) {
        long startedAt = System.nanoTime();
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            String pong = connection.ping();
            return "PONG".equalsIgnoreCase(pong)
                    ? healthy("redis", "Redis", "缓存、会话与延迟任务基础设施", elapsedMs(startedAt), checkedAt)
                    : degraded("redis", "Redis", "连接响应异常", elapsedMs(startedAt), checkedAt);
        } catch (Exception ignored) {
            return degraded("redis", "Redis", "连接探测失败", elapsedMs(startedAt), checkedAt);
        }
    }

    private AdminSystemOverview.ServiceHealth configurationState(
            String key,
            String name,
            String description,
            OffsetDateTime checkedAt,
            String... propertyNames) {
        boolean configured = true;
        for (String propertyName : propertyNames) {
            if (!StringUtils.hasText(environment.getProperty(propertyName))) {
                configured = false;
                break;
            }
        }
        return AdminSystemOverview.ServiceHealth.builder()
                .key(key)
                .name(name)
                .description(description)
                .status(configured ? "degraded" : "not-configured")
                .statusLabel(configured ? "已配置，未探测" : "未完整配置")
                .latencyMs(null)
                .checkedAt(checkedAt)
                .build();
    }

    private AdminSystemOverview.ServiceHealth healthy(
            String key,
            String name,
            String description,
            Long latencyMs,
            OffsetDateTime checkedAt) {
        return AdminSystemOverview.ServiceHealth.builder()
                .key(key)
                .name(name)
                .description(description)
                .status("healthy")
                .statusLabel("正常")
                .latencyMs(latencyMs)
                .checkedAt(checkedAt)
                .build();
    }

    private AdminSystemOverview.ServiceHealth degraded(
            String key,
            String name,
            String description,
            Long latencyMs,
            OffsetDateTime checkedAt) {
        return AdminSystemOverview.ServiceHealth.builder()
                .key(key)
                .name(name)
                .description(description)
                .status("degraded")
                .statusLabel("探测失败")
                .latencyMs(latencyMs)
                .checkedAt(checkedAt)
                .build();
    }

    private long elapsedMs(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }
}
