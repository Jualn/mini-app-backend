package cn.jualn.miniapp.module.publicevent.service.subscription;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.publicevent.entity.PublicEventSubscription;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventSubscriptionMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 订阅关系及其提交后缓存失效；对通知源只提供有界的接收者查询。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PublicEventSubscriptionService {

    private static final Integer STATUS_ACTIVE = 1;
    private static final Integer STATUS_CANCELLED = 2;
    private static final Duration CACHE_NULL_TTL = Duration.ofSeconds(30);

    private final PublicEventMapper examInfoMapper;
    private final PublicEventSubscriptionMapper examSubscriptionMapper;
    private final RedisService redisService;

    /** 下架或删除后仍可读取本人的历史关系；无关系时不泄漏不可见主体。 */
    public SubscriptionState getSubscriptionState(Long examId) {
        Long userId = requireUserId();
        PublicEventSubscription relation = examSubscriptionMapper.selectOne(new LambdaQueryWrapper<PublicEventSubscription>()
                .eq(PublicEventSubscription::getExamInfoId, examId).eq(PublicEventSubscription::getUserId, userId));
        if (relation == null) {
            var subject = examInfoMapper.selectByIdNotDeleted(examId);
            if (subject == null || !Integer.valueOf(1).equals(subject.getPublishStatus())) {
                throw ContractProblemException.notFound("资源不存在");
            }
        }
        boolean subscribed = relation != null && STATUS_ACTIVE.equals(relation.getStatus());
        return new SubscriptionState(subscribed,
                subscribed ? relation.getCreatedAt() : null);
    }

    @Transactional(rollbackFor = Exception.class)
    public SubscriptionState subscribeWithState(Long examId) {
        var unchanged = subscribeUnderLock(examId);
        return unchanged != null ? unchanged : getSubscriptionState(examId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void subscribeExam(Long examId) {
        subscribeUnderLock(examId);
    }

    /** An unchanged active row already supplies the complete receipt; writes keep their transactional readback. */
    private SubscriptionState subscribeUnderLock(Long examId) {
        Long userId = requireUserId();
        var event = examInfoMapper.selectForUpdate(examId);
        if (event == null || !Integer.valueOf(1).equals(event.getPublishStatus()))
            throw ContractProblemException.notFound("事项未发布或不可订阅");
        if (!Integer.valueOf(0).equals(event.getLifecycleStatus()))
            throw ContractProblemException.conflict("lifecycle-conflict", "Only an active public event can be subscribed");
        var existing = examSubscriptionMapper.selectOne(new LambdaQueryWrapper<PublicEventSubscription>()
                .eq(PublicEventSubscription::getExamInfoId, examId).eq(PublicEventSubscription::getUserId, userId));
        if (existing == null) {
            if (examSubscriptionMapper.insert(PublicEventSubscription.builder().examInfoId(examId).userId(userId)
                    .status(STATUS_ACTIVE).notifyEnable(1).build()) != 1)
                throw ContractProblemException.conflict("conflict", "订阅保存失败");
        } else if (!STATUS_ACTIVE.equals(existing.getStatus())) {
            if (examSubscriptionMapper.update(null, new LambdaUpdateWrapper<PublicEventSubscription>()
                    .set(PublicEventSubscription::getStatus, STATUS_ACTIVE).eq(PublicEventSubscription::getId, existing.getId())) != 1)
                throw ContractProblemException.conflict("conflict", "订阅恢复失败");
        }
        invalidateSubscriptionAfterCommit(examId, userId);
        return existing != null && STATUS_ACTIVE.equals(existing.getStatus())
                ? new SubscriptionState(true, existing.getCreatedAt()) : null;
    }

    /** 仍锁定同一主体；即使事项已下架也允许取消，重复取消不报错。 */
    @Transactional(rollbackFor = Exception.class)
    public void unsubscribeExam(Long examId) {
        Long userId = requireUserId();
        // Lock the same item as subscribe; cancellation remains possible after take-down.
        examInfoMapper.selectForUpdate(examId);
        examSubscriptionMapper.update(null, new LambdaUpdateWrapper<PublicEventSubscription>()
                .set(PublicEventSubscription::getStatus, STATUS_CANCELLED)
                .eq(PublicEventSubscription::getExamInfoId, examId).eq(PublicEventSubscription::getUserId, userId));
        invalidateSubscriptionAfterCommit(examId, userId);
    }

    public boolean isSubscribed(Long examId) {
        if (examId == null) return false;
        Long userId = requireUserId();

        String cacheKey = RedisKeyConstant.examSubscription(examId, userId);
        String cached = redisService.getString(cacheKey);
        if (redisService.isNullPlaceholder(cached)) {
            log.debug("[考试订阅] 用户 {} 考试 {} 订阅状态缓存命中：未订阅", userId, examId);
            return false;
        }

        if ("1".equals(cached)) {
            return true;
        }

        PublicEventSubscription subscription = examSubscriptionMapper.selectOne(
                new LambdaQueryWrapper<PublicEventSubscription>()
                        .select(PublicEventSubscription::getStatus)
                        .eq(PublicEventSubscription::getExamInfoId, examId)
                        .eq(PublicEventSubscription::getUserId, userId)
        );
        if (subscription == null) {
            redisService.setNullPlaceholder(cacheKey, CACHE_NULL_TTL);
            return false;
        }

        if (Objects.equals(subscription.getStatus(), STATUS_ACTIVE)) {
            redisService.set(cacheKey, "1", RedisKeyConstant.EXAM_SUBSCRIPTION_TTL);
            return true;
        }

        return false;
    }

    List<Long> listSubscriberUserIds(Long examId, long lastId, long upperUserId, int limit) {
        if (examId == null || upperUserId <= 0 || limit <= 0) return List.of();
        return examSubscriptionMapper.selectSubscriberUserIdsBounded(
                examId, lastId, upperUserId, Math.min(limit, 100));
    }

    long subscriberUpperBound(Long examId) {
        return examId == null ? 0L : examSubscriptionMapper.selectSubscriberUpperBound(examId);
    }

    private void invalidateSubscriptionAfterCommit(Long id, Long userId) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override public void afterCommit() {
                        try { redisService.delete(RedisKeyConstant.examSubscription(id, userId)); }
                        catch (RuntimeException e) { log.error("订阅缓存失效失败，id={}", id, e); }
                    }
                });
    }

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }

}
