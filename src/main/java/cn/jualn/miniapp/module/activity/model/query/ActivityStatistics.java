package cn.jualn.miniapp.module.activity.model.query;
public record ActivityStatistics(long submittedCount, long cancelledCount, long registrationTotal,
        long subscriberCount, java.time.LocalDateTime asOf) { }
