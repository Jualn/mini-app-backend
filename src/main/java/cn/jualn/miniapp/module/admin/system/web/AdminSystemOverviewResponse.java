package cn.jualn.miniapp.module.admin.system.web;

import java.time.OffsetDateTime;
import java.util.List;

public record AdminSystemOverviewResponse(
        String environment, String release, OffsetDateTime checkedAt, ApplicationHealth health,
        List<ServiceHealth> services, RuntimeMetrics runtimeMetrics, AsyncRuntime asyncRuntime) {
    public record ApplicationHealth(
            HealthState liveness, HealthState readiness) {}

    public record HealthState(
            String status, String statusLabel, String description) {}

    public record ServiceHealth(
            String key, String name, String description, String status, String statusLabel, Long latencyMs,
            OffsetDateTime checkedAt) {}

    public record RuntimeMetrics(
            String scope, OffsetDateTime startedAt, long uptimeSeconds, HttpMetrics http,
            ResourceMetrics resources, AsyncEventMetrics asyncEvents) {}

    public record HttpMetrics(
            boolean available, long requestCount, long serverErrorCount, Double averageDurationMs,
            Double maxDurationMs, List<HttpRouteMetric> routes) {}

    public record HttpRouteMetric(
            String method, String route, long requestCount, long serverErrorCount, double averageDurationMs,
            double maxDurationMs) {}

    public record ResourceMetrics(
            Long heapUsedBytes, Long heapMaxBytes, Long liveThreads, Double processCpuUsage,
            Double systemCpuUsage, Long hikariActive, Long hikariIdle, Long hikariPending,
            Long hikariMax, long gcPauseCount, double gcPauseTotalMs, double gcPauseMaxMs) {}

    public record AsyncEventMetrics(
            OutboxEventMetrics outbox, JobEventMetrics jobs, StreamEventMetrics stream) {}

    public record OutboxEventMetrics(
            long publishAttempts, long successCount, long failureCount, long retryCount, long deadCount) {}

    public record JobEventMetrics(
            long executionCount, long successCount, long retryCount, long deadCount,
            Double averageDurationMs, Double maxDurationMs) {}

    public record StreamEventMetrics(
            long deliveryCount, long successCount, long retryCount, long deadCount, long reclaimCount,
            Double averageDurationMs, Double maxDurationMs) {}

    public record AsyncRuntime(
            long sampleMaxAgeSeconds, boolean databaseAvailable, boolean streamAvailable, OutboxState outbox,
            JobState jobs, StreamState stream) {}

    public record OutboxState(
            Long pending, Long oldestPendingAgeSeconds) {}

    public record JobState(
            Long ready, Long running, Long retryWaiting, Long dead, Long oldestOverdueAgeSeconds) {}

    public record StreamState(
            Long length, Long lag, Long pending, Long consumers, Long oldestPendingAgeSeconds) {}
}
