package cn.jualn.miniapp.module.activity.web.management;
public record ActivityStatisticsVO(long submittedCount, long cancelledCount, long registrationTotal,
        long subscriberCount, java.time.OffsetDateTime asOf) { }
