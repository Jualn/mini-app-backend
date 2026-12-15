package cn.jualn.miniapp.module.notify.service.inbox;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.notify.bo.NotificationBO;
import cn.jualn.miniapp.module.notify.bo.NotificationPageBO;
import cn.jualn.miniapp.module.notify.converter.NotifyConverter;
import cn.jualn.miniapp.module.notify.entity.Notification;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/** Legacy inbox compatibility, independent from notification planning and worker execution. */
@Service
@RequiredArgsConstructor
public class LegacyNotificationInbox {
    private final NotificationMapper notificationMapper;
    private final RedisService redisService;
    private final NotifyConverter notifyConverter;

    public PageResult<NotificationBO> pageCurrentUserNotifications(NotificationPageBO query) {
        Long userId = requireCurrentUserId();
        NotificationPageBO actualQuery = query == null ? new NotificationPageBO() : query;
        int pageSize = normalizePageSize(actualQuery.getPageSize());
        Integer type = actualQuery.getType() != null ? actualQuery.getType().getCode() : null;

        List<Notification> list = notificationMapper.selectLegacyInbox(userId, actualQuery.getLastId(), type,
                actualQuery.getIsRead(), pageSize);
        List<NotificationBO> resultList = notifyConverter.toBOList(list);

        PageResult<NotificationBO> result = PageResult.of(resultList, list.size() == pageSize);
        result.setNextCursor(resultList.isEmpty() ? null : resultList.get(resultList.size() - 1).getId());
        return result;
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Long countCurrentUnreadNotifications() {
        Long userId = requireCurrentUserId();
        Long count = notificationMapper.countCanonicalUnread(userId);
        return count == null ? 0L : count;

    }

    @Transactional(rollbackFor = Exception.class)
    public void markAsRead(Long notificationId) {
        Long userId = requireCurrentUserId();
        notificationMapper.ensureInboxCounter(userId);
        notificationMapper.lockInboxHead(userId);

        Integer state = notificationMapper.selectCanonicalReadState(notificationId, userId);
        if (state == null) {
            throw ContractProblemException.notFound("通知不存在");
        }
        if (state == 1) {
            return;
        }
        notificationMapper.markCanonicalRead(notificationId, userId);
        notificationMapper.advanceReadVersion(userId);
        afterCommit(() -> redisService.delete(RedisKeyConstant.userUnreadCount(userId)));
    }

    @Transactional(rollbackFor = Exception.class)
    public void markAllAsRead() {
        Long userId = requireCurrentUserId();
        notificationMapper.ensureInboxCounter(userId);
        notificationMapper.lockInboxHead(userId);
        notificationMapper.markAllCanonicalRead(userId);
        notificationMapper.advanceReadVersion(userId);
        afterCommit(() -> redisService.delete(RedisKeyConstant.userUnreadCount(userId)));
    }

    private void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private Long requireCurrentUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或登录态已过期");
        }
        return userId;
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize <= 0) {
            return 20;
        }
        return Math.min(pageSize, 50);
    }
}
