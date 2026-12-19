package cn.jualn.miniapp.module.activity.service.notification;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.activity.model.notification.ActivitySubscription;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.activity.model.notification.ActivityNotificationChange;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.entity.ActivityEnrollment;
import cn.jualn.miniapp.module.activity.mapper.ActivityEnrollmentMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** 管理活动订阅与通知开关；正式报名仅用于通知接收人范围的只读投影。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActivityEnrollmentServiceImpl implements ActivityEnrollmentService {
    private final cn.jualn.miniapp.module.activity.api.ActivityVisibility visibility;

    private static final Integer STATUS_ACTIVE = 1;
    private static final Integer STATUS_CANCELLED = 2;
    private static final Duration CACHE_NULL_TTL = Duration.ofSeconds(30);

    private final ActivityEnrollmentMapper activityEnrollmentMapper;
    private final ActivityMapper activityMapper;
    private final cn.jualn.miniapp.module.activity.service.notification.ActivityReminderCatchUp reminderCatchUp;
    private final RedisService redisService;
    private final SubjectExistenceService targetValidator;

    /** 先检查活动可见性；仅在没有订阅关系时校验当前发布状态。 */
    @Override
    public ActivitySubscription getSubscriptionState(Long activityId) {
        Long userId = requireUserId();
        visibility.requireVisible(activityId,userId);
        ActivityEnrollment relation = activityEnrollmentMapper.selectOne(new LambdaQueryWrapper<ActivityEnrollment>()
                .eq(ActivityEnrollment::getActivityId, activityId).eq(ActivityEnrollment::getUserId, userId));
        if (relation == null) {
            var subject = activityMapper.selectByIdNotDeleted(activityId);
            if (subject == null || !Integer.valueOf(1).equals(subject.getPublishStatus())) {
                throw ContractProblemException.notFound("资源不存在");
            }
        }
        boolean subscribed = relation != null && Integer.valueOf(1).equals(relation.getStatus());
        return new ActivitySubscription(subscribed,
                subscribed ? relation.getCreatedAt() : null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ActivitySubscription subscribeWithState(Long activityId) {
        enrollActivity(activityId);
        return getSubscriptionState(activityId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void enrollActivity(Long activityId) {
        Long userId = requireUserId();
        visibility.requireVisible(activityId,userId);
        var event = activityMapper.selectForUpdate(activityId);
        var existing = activityEnrollmentMapper.selectOne(new LambdaQueryWrapper<ActivityEnrollment>()
                .eq(ActivityEnrollment::getActivityId, activityId).eq(ActivityEnrollment::getUserId, userId));
        // PUT is idempotent: an existing fact survives later withdrawal or lifecycle changes.
        if (existing != null && Integer.valueOf(STATUS_ACTIVE).equals(existing.getStatus())) {
            return;
        }
        if (event == null || !Integer.valueOf(1).equals(event.getPublishStatus()))
            throw ContractProblemException.notFound("事项未发布或不可订阅");
        if (!Integer.valueOf(0).equals(event.getLifecycleStatus()))
            throw ContractProblemException.conflict("lifecycle-conflict", "Only an active activity can be subscribed");
        if (existing == null) {
            if (activityEnrollmentMapper.insert(ActivityEnrollment.builder().activityId(activityId).userId(userId)
                    .status(1).notifyEnable(1).type(2).build()) != 1)
                throw ContractProblemException.conflict("conflict", "订阅保存失败");
        } else if (!Integer.valueOf(1).equals(existing.getStatus())) {
            if (activityEnrollmentMapper.update(null, new LambdaUpdateWrapper<ActivityEnrollment>()
                    .set(ActivityEnrollment::getStatus, 1).eq(ActivityEnrollment::getId, existing.getId())) != 1)
                throw ContractProblemException.conflict("conflict", "订阅恢复失败");
        }
        reminderCatchUp.joined(event, userId, false);
        invalidateSubscriptionAfterCommit(activityId, userId);
    }

    /** 取消保留订阅记录，便于重新订阅。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unEnrollActivity(Long activityId) {
        Long userId = requireUserId();
        // Lock the same item as subscribe; cancellation remains possible after take-down.
        activityMapper.selectForUpdate(activityId);
        activityEnrollmentMapper.update(null, new LambdaUpdateWrapper<ActivityEnrollment>()
                .set(ActivityEnrollment::getStatus, STATUS_CANCELLED)
                .eq(ActivityEnrollment::getActivityId, activityId).eq(ActivityEnrollment::getUserId, userId));
        invalidateSubscriptionAfterCommit(activityId, userId);
    }

    /** 以订阅状态缓存判断是否已订阅，不用于判断正式报名状态。 */
    @Override
    public boolean isEnrolled(Long activityId) {
        if (activityId == null) return false;
        Long userId = requireUserId();
        String cacheKey = RedisKeyConstant.activityEnrollment(activityId, userId);

        String cached = redisService.getString(cacheKey);
        if (redisService.isNullPlaceholder(cached)) {
            log.debug("[活动订阅] 用户 {} 活动 {} 订阅状态缓存命中：未订阅", userId, activityId);
            return false;
        }

        if ("1".equals(cached)) {
            return true;
        }

        ActivityEnrollment enrollment = activityEnrollmentMapper.selectOne(
                new LambdaQueryWrapper<ActivityEnrollment>()
                        .select(ActivityEnrollment::getStatus)
                        .eq(ActivityEnrollment::getActivityId, activityId)
                        .eq(ActivityEnrollment::getUserId, userId)
        );

        if (enrollment == null) {
            redisService.setNullPlaceholder(cacheKey, CACHE_NULL_TTL);
            return false;
        }

        if (Objects.equals(enrollment.getStatus(), STATUS_ACTIVE)) {
            redisService.set(cacheKey, "1", RedisKeyConstant.ACTIVITY_ENROLL_TTL);
            return true;
        }
        return false;
    }

    /** 读取本人订阅记录；缓存未命中时查询数据库并回填。 */
    private ActivityEnrollment getEnrollment(Long activityId) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return null;
        }
        if (activityId == null) {
            return null;
        }

        String cacheKey = RedisKeyConstant.activityEnrollment(activityId, userId);
        ActivityEnrollment cached = redisService.get(cacheKey, ActivityEnrollment.class);
        if (cached != null) {
            return cached;
        }

        ActivityEnrollment enrollment = activityEnrollmentMapper.selectByActivityIdAndUserId(activityId, userId);
        if (enrollment != null) {
            cacheEnrollment(enrollment);
        }
        return enrollment;
    }

    /** 更新本人订阅的通知开关。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateNotifyEnable(ActivityNotificationChange command) {
        Long userId = requireUserId();
        ActivityEnrollment enrollment = getEnrollment(command.getActivityId());
        if (enrollment == null) {
            throw ContractProblemException.notFound("订阅记录不存在");
        }

        enrollment.setNotifyEnable(command.getNotifyEnable());
        activityEnrollmentMapper.updateById(enrollment);
        cacheEnrollment(enrollment);
        log.info("[活动订阅] 用户 {} 更新活动 {} 通知状态为 {}", userId, command.getActivityId(), command.getNotifyEnable());
    }

    @Override
    public List<Long> listEnrolledUserIds(Long activityId, long lastId, int limit) {
        if (activityId == null) return java.util.List.of();
        return activityEnrollmentMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ActivityEnrollment>()
                        .select(ActivityEnrollment::getUserId)
                        .eq(ActivityEnrollment::getActivityId, activityId)
                        .eq(ActivityEnrollment::getStatus, 1)
                        .eq(ActivityEnrollment::getNotifyEnable, 1)
                        .gt(lastId > 0, ActivityEnrollment::getUserId, lastId)
                        .orderByAsc(ActivityEnrollment::getUserId)
                        .last(" LIMIT " + limit)
        ).stream().map(ActivityEnrollment::getUserId).toList();
    }

    @Override
    public List<Long> listNotifyEnabledUnregisteredUserIds(Long activityId, long lastId, int limit) {
        if (activityId == null || limit <= 0) return java.util.List.of();
        return activityEnrollmentMapper.selectNotifyEnabledUnregisteredUserIds(activityId, lastId, limit);
    }

    @Override
    public List<Long> listSubscriberOrRegisteredUserIds(Long activityId, long lastId, long upperUserId, int limit) {
        if (activityId == null || upperUserId <= 0 || limit <= 0) return List.of();
        return activityEnrollmentMapper.selectSubscriberOrRegisteredUserIds(
                activityId, lastId, upperUserId, Math.min(limit, 100));
    }

    @Override
    public long subscriberOrRegisteredUpperBound(Long activityId) {
        return activityId == null ? 0L : activityEnrollmentMapper.selectSubscriberOrRegisteredUpperBound(activityId);
    }

    @Override
    public Set<Long> listEnrolledActivityIds(List<Long> activityIds) {
        Long userId = UserContext.getUserId();
        if (userId == null || activityIds == null || activityIds.isEmpty()) {
            return Set.of();
        }
        List<Long> enrolledIds = activityEnrollmentMapper.selectEnrolledActivityIds(userId, activityIds);
        if (enrolledIds == null || enrolledIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(enrolledIds);
    }

    private void invalidateSubscriptionAfterCommit(Long id, Long userId) {
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            redisService.delete(RedisKeyConstant.activityEnrollment(id, userId));
                        } catch (RuntimeException e) {
                            log.error("订阅缓存失效失败，id={}", id, e);
                        }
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

    @Override
    public long countActiveSubscribers(Long activityId) {
        return activityEnrollmentMapper.selectCount(
                new LambdaQueryWrapper<ActivityEnrollment>()
                        .eq(ActivityEnrollment::getActivityId, activityId)
                        .eq(ActivityEnrollment::getStatus, STATUS_ACTIVE));
    }

    @Override
    public long countNotifyEnabledSubscribers(Long activityId) {
        return activityEnrollmentMapper.selectCount(
                new LambdaQueryWrapper<ActivityEnrollment>()
                        .eq(ActivityEnrollment::getActivityId, activityId)
                        .eq(ActivityEnrollment::getStatus, STATUS_ACTIVE)
                        .eq(ActivityEnrollment::getNotifyEnable, 1));
    }

    private void requireActivityExists(Long activityId) {
        if (activityId == null) {
            throw ContractProblemException.badRequest("activityId 不能为空");
        }
        String cacheKey = RedisKeyConstant.targetExists(TargetType.ACTIVITY.getKey(), activityId);
        String cached = redisService.getString(cacheKey);
        if ("1".equals(cached)) {
            return;
        }
        if (redisService.isNullPlaceholder(cached)) {
            throw ContractProblemException.notFound("活动不存在");
        }

        boolean exists = activityMapper.exists(
                new LambdaQueryWrapper<Activity>()
                        .eq(Activity::getId, activityId)
                        .isNull(Activity::getDeletedAt)
        );
        if (exists) {
            redisService.set(cacheKey, "1", RedisKeyConstant.TARGET_EXIST_TTL);
        } else {
            redisService.setNullPlaceholder(cacheKey, RedisKeyConstant.TARGET_EXIST_TTL);
        }
        if (!exists) {
            throw ContractProblemException.notFound("活动不存在");
        }
    }

    private void cacheEnrollment(ActivityEnrollment enrollment) {
        if (enrollment == null || enrollment.getActivityId() == null || enrollment.getUserId() == null) {
            return;
        }
        redisService.set(
                RedisKeyConstant.activityEnrollment(enrollment.getActivityId(), enrollment.getUserId()),
                enrollment,
                RedisKeyConstant.ACTIVITY_ENROLL_TTL
        );
    }

}
