package cn.jualn.miniapp.module.interact.service.like;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 仅使旧读路径的缓存提交后失效；新读路径不依赖缓存，也不从它重建持久化统计。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LikeCache {
    private final RedisService redisService;

    void afterChange(Long userId, TargetType type, Long targetId, boolean changed) {
        afterCommit(() -> {
            try {
                redisService.delete(RedisKeyConstant.likeStatus(userId, type.getKey(), targetId));
                if (changed) redisService.delete(RedisKeyConstant.likeCount(type.getKey(), targetId));
            } catch (RuntimeException failure) {
                log.warn("Legacy like cache invalidation failed, targetType={}", type, failure);
            }
        });
    }

    /**
     * 在事务提交后执行任务；若无活动事务则立即执行。
     *
     * <p>所有缓存写操作通过此方法注册，保证事务回滚时缓存不被脏写。
     */
    private void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            task.run();
                        }
                    });
        } else {
            task.run();
        }
    }
}
