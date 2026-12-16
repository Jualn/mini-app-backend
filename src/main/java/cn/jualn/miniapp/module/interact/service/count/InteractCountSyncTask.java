package cn.jualn.miniapp.module.interact.service.count;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 普通浏览近似增量。点赞直接聚合 like_record；Article 和社区帖的每日浏览不依赖此扫描。
 * Redis 取走增量和标记后，新增浏览会重新登记；DB 写成功后不能再删除标记。
 * Redis 丢失、取走后进程退出、DB 结果未知仍可能丢数，此路径没有持久事件或幂等收据。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InteractCountSyncTask {
    private static final int MAX_TARGETS = 512;
    private static final String INDEX = RedisKeyConstant.VIEW_DIRTY_SET;
    private final RedisService redisService;
    private final InteractionSubjects subjects;

    @Scheduled(cron = "0 */5 * * * ?", zone = "Asia/Shanghai")
    public void syncInteractCounts() {
        int synced = 0;
        int failed = 0;
        for (String key : redisService.sampleMembers(INDEX, MAX_TARGETS)) {
            CounterTarget target = parseCounterTarget(key);
            if (target == null) {
                // No supported writer produces this key. Never take or delete an arbitrary Redis value.
                redisService.sRemove(INDEX, key);
                continue;
            }
            Long delta = redisService.takePendingDelta(key, INDEX);
            if (delta == null) {
                failed++;
                continue;
            }
            if (delta == 0) continue;
            if (applyDelta(key, target, delta)) synced++;
            else failed++;
        }
        if (failed != 0) log.warn("View projection scan incomplete: synced={}, failed={}", synced, failed);
        else if (synced != 0) log.debug("View projection scan complete: synced={}", synced);
    }

    private boolean applyDelta(String key, CounterTarget target, long delta) {
        try {
            if (subjects.require(target.type()).incrementViews(target.id(), delta) > 0) return true;
        } catch (CannotGetJdbcConnectionException | PessimisticLockingFailureException notWritten) {
            // The single autocommit statement did not execute or was rejected by the database.
            log.warn("View increment not applied, type={}, failure={}", target.type(), notWritten.getClass().getSimpleName());
        } catch (RuntimeException unknown) {
            // A lost response is not proof of rollback. Re-applying a possibly committed delta double counts it.
            log.warn("View increment outcome unknown, not replayed, type={}, failure={}",
                    target.type(), unknown.getClass().getSimpleName());
            return false;
        }
        // No rows affected or known rejection: add to (never overwrite) concurrent arrivals and re-register.
        if (!redisService.addPendingDelta(key, INDEX, delta, RedisKeyConstant.VIEW_DELTA_TTL)) {
            log.warn("View delta restoration not confirmed, type={}", target.type());
        }
        return false;
    }

    private CounterTarget parseCounterTarget(String key) {
        if (key == null || !key.startsWith(RedisKeyConstant.VIEW_DELTA_PREFIX)) return null;
        int separator = key.lastIndexOf(':');
        try {
            long id = Long.parseLong(key.substring(separator + 1));
            if (id <= 0) return null;
            for (TargetType type : new TargetType[] {TargetType.POST, TargetType.ACTIVITY, TargetType.EXAM}) {
                if (RedisKeyConstant.viewDelta(type.getKey(), id).equals(key)) return new CounterTarget(type, id);
            }
        } catch (NumberFormatException ignored) {
            // Only the bad index entry may be discarded.
        }
        return null;
    }

    private record CounterTarget(TargetType type, long id) {}
}
