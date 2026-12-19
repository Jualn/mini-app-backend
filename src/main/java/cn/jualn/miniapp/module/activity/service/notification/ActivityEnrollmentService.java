package cn.jualn.miniapp.module.activity.service.notification;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.model.notification.ActivityNotificationChange;

import java.util.List;
import java.util.Set;

/**
 * 活动订阅及通知接收人查询。历史 Enroll 名称指 activity_enrollment 的订阅关系，
 * 不写入正式报名记录，也不占用报名名额。
 */
public interface ActivityEnrollmentService {
    /** 按当前可见范围读取本人订阅关系；已存在的关系不要求活动仍处于发布状态。 */
    cn.jualn.miniapp.module.activity.model.notification.ActivitySubscription getSubscriptionState(Long activityId);

    cn.jualn.miniapp.module.activity.model.notification.ActivitySubscription subscribeWithState(Long activityId);

    /**
     * 订阅活动或恢复已取消的订阅。重复订阅不新增记录。
     * @throws ContractProblemException 当前用户未登录或活动不可订阅
     */
    void enrollActivity(Long activityId);

    /** 取消本人订阅；即使活动下架也可以取消。不会取消正式报名。 */
    void unEnrollActivity(Long activityId);

    /** 查询当前用户是否已订阅活动；使用订阅缓存。 */
    boolean isEnrolled(Long activityId);

    /** 更新本人订阅记录的通知开关。 */
    void updateNotifyEnable(ActivityNotificationChange command);

    /** 按用户 ID 升序列出当前开启通知的订阅者，游标不含 lastId。 */
    List<Long> listEnrolledUserIds(Long activityId, long lastId, int limit);

    /** 列出当前开启通知且没有有效平台报名的订阅者。 */
    List<Long> listNotifyEnabledUnregisteredUserIds(Long activityId, long lastId, int limit);

    /** 读取订阅者与正式报名者的合并接收人范围。 */
    List<Long> listSubscriberOrRegisteredUserIds(Long activityId, long lastId, long upperUserId, int limit);

    long subscriberOrRegisteredUpperBound(Long activityId);

    /** 批量读取当前用户已订阅的活动 ID。 */
    Set<Long> listEnrolledActivityIds(List<Long> activityIds);

    long countActiveSubscribers(Long activityId);

    long countNotifyEnabledSubscribers(Long activityId);

}
