package cn.jualn.miniapp.module.admin.system.web;

import cn.jualn.miniapp.module.admin.system.service.AdminSystemOverview;
import org.springframework.stereotype.Component;

/** The overview is fully calculated before it reaches this HTTP adapter. */
@Component
class AdminSystemConverter {

    AdminSystemOverviewResponse toResponse(AdminSystemOverview value) {
        return new AdminSystemOverviewResponse(
                value.getEnvironment(),
                value.getRelease(),
                value.getCheckedAt(),
                toApplicationHealth(value.getHealth()),
                value.getServices().stream().map(this::toServiceHealth).toList(),
                toRuntimeMetrics(value.getRuntimeMetrics()),
                toAsyncRuntime(value.getAsyncRuntime()));
    }

    private AdminSystemOverviewResponse.ApplicationHealth toApplicationHealth(AdminSystemOverview.ApplicationHealth value) {
        return new AdminSystemOverviewResponse.ApplicationHealth(
                toHealthState(value.getLiveness()),
                toHealthState(value.getReadiness()));
    }

    private AdminSystemOverviewResponse.HealthState toHealthState(AdminSystemOverview.HealthState value) {
        return new AdminSystemOverviewResponse.HealthState(
                value.getStatus(),
                value.getStatusLabel(),
                value.getDescription());
    }

    private AdminSystemOverviewResponse.ServiceHealth toServiceHealth(AdminSystemOverview.ServiceHealth value) {
        return new AdminSystemOverviewResponse.ServiceHealth(
                value.getKey(),
                value.getName(),
                value.getDescription(),
                value.getStatus(),
                value.getStatusLabel(),
                value.getLatencyMs(),
                value.getCheckedAt());
    }

    private AdminSystemOverviewResponse.RuntimeMetrics toRuntimeMetrics(AdminSystemOverview.RuntimeMetrics value) {
        return new AdminSystemOverviewResponse.RuntimeMetrics(
                value.getScope(),
                value.getStartedAt(),
                value.getUptimeSeconds(),
                toHttpMetrics(value.getHttp()),
                toResourceMetrics(value.getResources()),
                toAsyncEventMetrics(value.getAsyncEvents()));
    }

    private AdminSystemOverviewResponse.HttpMetrics toHttpMetrics(AdminSystemOverview.HttpMetrics value) {
        return new AdminSystemOverviewResponse.HttpMetrics(
                value.isAvailable(),
                value.getRequestCount(),
                value.getServerErrorCount(),
                value.getAverageDurationMs(),
                value.getMaxDurationMs(),
                value.getRoutes().stream().map(this::toHttpRouteMetric).toList());
    }

    private AdminSystemOverviewResponse.HttpRouteMetric toHttpRouteMetric(AdminSystemOverview.HttpRouteMetric value) {
        return new AdminSystemOverviewResponse.HttpRouteMetric(
                value.getMethod(),
                value.getRoute(),
                value.getRequestCount(),
                value.getServerErrorCount(),
                value.getAverageDurationMs(),
                value.getMaxDurationMs());
    }

    private AdminSystemOverviewResponse.ResourceMetrics toResourceMetrics(AdminSystemOverview.ResourceMetrics value) {
        return new AdminSystemOverviewResponse.ResourceMetrics(
                value.getHeapUsedBytes(),
                value.getHeapMaxBytes(),
                value.getLiveThreads(),
                value.getProcessCpuUsage(),
                value.getSystemCpuUsage(),
                value.getHikariActive(),
                value.getHikariIdle(),
                value.getHikariPending(),
                value.getHikariMax(),
                value.getGcPauseCount(),
                value.getGcPauseTotalMs(),
                value.getGcPauseMaxMs());
    }

    private AdminSystemOverviewResponse.AsyncEventMetrics toAsyncEventMetrics(AdminSystemOverview.AsyncEventMetrics value) {
        return new AdminSystemOverviewResponse.AsyncEventMetrics(
                toOutboxEventMetrics(value.getOutbox()),
                toJobEventMetrics(value.getJobs()),
                toStreamEventMetrics(value.getStream()));
    }

    private AdminSystemOverviewResponse.OutboxEventMetrics toOutboxEventMetrics(AdminSystemOverview.OutboxEventMetrics value) {
        return new AdminSystemOverviewResponse.OutboxEventMetrics(
                value.getPublishAttempts(),
                value.getSuccessCount(),
                value.getFailureCount(),
                value.getRetryCount(),
                value.getDeadCount());
    }

    private AdminSystemOverviewResponse.JobEventMetrics toJobEventMetrics(AdminSystemOverview.JobEventMetrics value) {
        return new AdminSystemOverviewResponse.JobEventMetrics(
                value.getExecutionCount(),
                value.getSuccessCount(),
                value.getRetryCount(),
                value.getDeadCount(),
                value.getAverageDurationMs(),
                value.getMaxDurationMs());
    }

    private AdminSystemOverviewResponse.StreamEventMetrics toStreamEventMetrics(AdminSystemOverview.StreamEventMetrics value) {
        return new AdminSystemOverviewResponse.StreamEventMetrics(
                value.getDeliveryCount(),
                value.getSuccessCount(),
                value.getRetryCount(),
                value.getDeadCount(),
                value.getReclaimCount(),
                value.getAverageDurationMs(),
                value.getMaxDurationMs());
    }

    private AdminSystemOverviewResponse.AsyncRuntime toAsyncRuntime(AdminSystemOverview.AsyncRuntime value) {
        return new AdminSystemOverviewResponse.AsyncRuntime(
                value.getSampleMaxAgeSeconds(),
                value.isDatabaseAvailable(),
                value.isStreamAvailable(),
                toOutboxState(value.getOutbox()),
                toJobState(value.getJobs()),
                toStreamState(value.getStream()));
    }

    private AdminSystemOverviewResponse.OutboxState toOutboxState(AdminSystemOverview.OutboxState value) {
        return new AdminSystemOverviewResponse.OutboxState(
                value.getPending(),
                value.getOldestPendingAgeSeconds());
    }

    private AdminSystemOverviewResponse.JobState toJobState(AdminSystemOverview.JobState value) {
        return new AdminSystemOverviewResponse.JobState(
                value.getReady(),
                value.getRunning(),
                value.getRetryWaiting(),
                value.getDead(),
                value.getOldestOverdueAgeSeconds());
    }

    private AdminSystemOverviewResponse.StreamState toStreamState(AdminSystemOverview.StreamState value) {
        return new AdminSystemOverviewResponse.StreamState(
                value.getLength(),
                value.getLag(),
                value.getPending(),
                value.getConsumers(),
                value.getOldestPendingAgeSeconds());
    }
}
