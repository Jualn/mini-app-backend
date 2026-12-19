package cn.jualn.miniapp.infrastructure.cache;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** 同一组件的连续 Redis 故障限频记录。 */
@RequiredArgsConstructor
final class RedisFailureLog {
    private final Logger log;
    private static final long FAILURE_LOG_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(30);
    private final AtomicLong lastFailureLogAt = new AtomicLong();

    void recordFailure(String operation, Exception failure) {
        long now = System.nanoTime();
        long previous = lastFailureLogAt.get();
        if ((previous == 0 || now - previous >= FAILURE_LOG_INTERVAL_NANOS)
                && lastFailureLogAt.compareAndSet(previous, now)) {
            log.warn("result=degraded errorCategory=redis operation={} exceptionType={}",
                    operation, failure.getClass().getSimpleName());
        }
    }
}
