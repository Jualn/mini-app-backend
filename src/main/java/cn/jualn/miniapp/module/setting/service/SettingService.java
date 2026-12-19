package cn.jualn.miniapp.module.setting.service;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.setting.model.UserSettings;
import cn.jualn.miniapp.module.setting.entity.UserSetting;
import cn.jualn.miniapp.module.setting.mapper.UserSettingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 仅维护本人旧 user_setting 行及其缓存；现行通知偏好由 Notify 独立维护。
 * 读取缺失行会按数据库默认值初始化，仍须保留原事务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettingService {

    private final UserSettingMapper userSettingMapper;
    private final RedisService redisService;
    private final UserSettingMapping mapping;

    @Transactional(rollbackFor = Exception.class)
    public UserSettings getCurrentSetting() {
        Long userId = UserContext.requireUserId();

        UserSettings setting = getSetting(userId);
        log.debug("[SettingService.getCurrentSetting][完成] userId={}", userId);
        return setting;
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateCurrentSetting(UserSettings settings) {
        Long userId = UserContext.requireUserId();
        log.debug("[SettingService.updateCurrentSetting][开始] userId={}", userId);
        ensureSettingExists(userId);
        userSettingMapper.selectByIdForUpdate(userId);
        UserSetting setting = mapping.toEntity(settings);

        setting.setUserId(userId);
        userSettingMapper.updateById(setting);
        invalidateSettingAfterCommit(userId);

        log.debug("[SettingService.updateCurrentSetting][完成] userId={}", userId);
    }

    private UserSettings getSetting(Long userId) {
        String settingsCacheKey = RedisKeyConstant.userSetting(userId);
        UserSettings cachedSetting = redisService.get(settingsCacheKey, UserSettings.class);
        if (cachedSetting != null) {
            log.debug("[SettingService.getSetting][从缓存加载] userId={}", userId);
            return cachedSetting;
        }

        return loadOrCreateSetting(userId, settingsCacheKey);
    }

    private UserSettings loadOrCreateSetting(Long userId, String settingsCacheKey) {
        UserSetting setting = userSettingMapper.selectById(userId);
        if (setting == null) {
            ensureSettingExists(userId);
            setting = userSettingMapper.selectById(userId);
        }
        UserSettings settings = mapping.toSettings(setting);
        redisService.set(settingsCacheKey, settings, RedisKeyConstant.USER_SETTING_TTL);
        return settings;
    }

    private void ensureSettingExists(Long userId) {
        if (userSettingMapper.selectById(userId) != null) return;
        try {
            userSettingMapper.insert(UserSetting.builder().userId(userId).build());
        } catch (DuplicateKeyException e) {
            log.debug("[SettingService.ensureSettingExists][并发初始化] userId={}", userId);
        }
    }

    private void invalidateSettingAfterCommit(Long userId) {
        Runnable invalidation = () -> redisService.delete(RedisKeyConstant.userSetting(userId));
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidation.run();
                }
            });
        } else {
            invalidation.run();
        }
    }
}
