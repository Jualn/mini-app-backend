package cn.jualn.miniapp.module.admin.system.service;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.List;

@Value
@Builder
public class AdminSystemOverview {

    private String environment;
    private String release;
    private OffsetDateTime checkedAt;
    private ApplicationHealth health;
    private List<ServiceHealth> services;
    private RuntimeMetrics runtimeMetrics;
    private AsyncRuntime asyncRuntime;

    @Value
    @Builder
    public static class ApplicationHealth {
        private HealthState liveness;
        private HealthState readiness;
    }

    @Value
    @Builder
    public static class HealthState {
        private String status;
        private String statusLabel;
        private String description;
    }

    @Value
    @Builder
    public static class ServiceHealth {
        private String key;
        private String name;
        private String description;
        private String status;
        private String statusLabel;
        private Long latencyMs;
        private OffsetDateTime checkedAt;
    }

    @Value
    @Builder
    public static class RuntimeMetrics {
        private String scope;
        private OffsetDateTime startedAt;
        private long uptimeSeconds;
        private HttpMetrics http;
        private ResourceMetrics resources;
        private AsyncEventMetrics asyncEvents;
    }

    @Value
    @Builder
    public static class HttpMetrics {
        private boolean available;
        private long requestCount;
        private long serverErrorCount;
        private Double averageDurationMs;
        private Double maxDurationMs;
        private List<HttpRouteMetric> routes;
    }

    @Value
    @Builder
    public static class HttpRouteMetric {
        private String method;
        private String route;
        private long requestCount;
        private long serverErrorCount;
        private double averageDurationMs;
        private double maxDurationMs;
    }

    @Value
    @Builder
    public static class ResourceMetrics {
        private Long heapUsedBytes;
        private Long heapMaxBytes;
        private Long liveThreads;
        private Double processCpuUsage;
        private Double systemCpuUsage;
        private Long hikariActive;
        private Long hikariIdle;
        private Long hikariPending;
        private Long hikariMax;
        private long gcPauseCount;
        private double gcPauseTotalMs;
        private double gcPauseMaxMs;
    }

    @Value
    @Builder
    public static class AsyncEventMetrics {
        private OutboxEventMetrics outbox;
        private JobEventMetrics jobs;
        private StreamEventMetrics stream;
    }

    @Value
    @Builder
    public static class OutboxEventMetrics {
        private long publishAttempts;
        private long successCount;
        private long failureCount;
        private long retryCount;
        private long deadCount;
    }

    @Value
    @Builder
    public static class JobEventMetrics {
        private long executionCount;
        private long successCount;
        private long retryCount;
        private long deadCount;
        private Double averageDurationMs;
        private Double maxDurationMs;
    }

    @Value
    @Builder
    public static class StreamEventMetrics {
        private long deliveryCount;
        private long successCount;
        private long retryCount;
        private long deadCount;
        private long reclaimCount;
        private Double averageDurationMs;
        private Double maxDurationMs;
    }

    @Value
    @Builder
    public static class AsyncRuntime {
        private long sampleMaxAgeSeconds;
        private boolean databaseAvailable;
        private boolean streamAvailable;
        private OutboxState outbox;
        private JobState jobs;
        private StreamState stream;
    }

    @Value
    @Builder
    public static class OutboxState {
        private Long pending;
        private Long oldestPendingAgeSeconds;
    }

    @Value
    @Builder
    public static class JobState {
        private Long ready;
        private Long running;
        private Long retryWaiting;
        private Long dead;
        private Long oldestOverdueAgeSeconds;
    }

    @Value
    @Builder
    public static class StreamState {
        private Long length;
        private Long lag;
        private Long pending;
        private Long consumers;
        private Long oldestPendingAgeSeconds;
    }
}
