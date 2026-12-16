package cn.jualn.miniapp.module.user.service.profile;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.service.candidate.ProfileSafetyCheckService;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import static cn.jualn.miniapp.module.user.service.profile.ProfileCandidatePreparation.invalidProfile;

/** Personal and effective profiles share the same safety checks and locked final update. */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserProfiles {
    private final UserProfileMapper userProfileMapper;
    private final ProfileCandidatePreparation preparation;
    private final RedisService redisService;
    private final ProfileMapping mapping;
    private final MediaService mediaService;
    private final PlatformTransactionManager transactionManager;

    public EffectiveProfile getEffectiveProfile(Long userId) {
        Long actorId = requireUserId();
        UserProfile actor = requireProfile(actorId);
        assertProfileAllowed(actor);
        return effectiveProfile(userId == null || actorId.equals(userId) ? actor : requireProfile(userId));
    }

    @Transactional(propagation = Propagation.NEVER)
    public EffectiveProfile updateEffectiveProfile(ProfileUpdateCommand command) {
        if (command == null || command.getAvatarUrl() != null || command.getBackgroundUrl() != null
                || command.getGender() != null) {
            throw invalidProfile("/", "INVALID", "仅允许修改昵称、头像引用、背景引用和简介");
        }
        CurrentProfile saved = updateCurrentProfile(command);
        return EffectiveProfile.builder().userId(saved.getId()).nickname(saved.getNickname())
                .avatarUrl(StringUtils.hasText(saved.getAvatarUrl()) ? saved.getAvatarUrl() : null)
                .backgroundUrl(StringUtils.hasText(saved.getBackgroundUrl()) ? saved.getBackgroundUrl() : null)
                .bio(Objects.requireNonNullElse(saved.getBio(), "")).build();
    }

    private UserProfile requireProfile(Long userId) {
        UserProfile profile = userProfileMapper.selectById(userId);
        if (profile == null) throw ContractProblemException.notFound("用户不存在");
        return profile;
    }

    private EffectiveProfile effectiveProfile(UserProfile profile) {
        if (profile.getNickname() == null) {
            throw new IllegalStateException("Profile nickname requires historical-data remediation");
        }
        return EffectiveProfile.builder().userId(profile.getId()).nickname(profile.getNickname())
                .avatarUrl(StringUtils.hasText(profile.getAvatarUrl()) ? profile.getAvatarUrl() : null)
                .backgroundUrl(StringUtils.hasText(profile.getBackgroundUrl()) ? profile.getBackgroundUrl() : null)
                .bio(Objects.requireNonNullElse(profile.getBio(), "")).build();
    }

    private void assertProfileAllowed(UserProfile profile) {
        if (Objects.equals(profile.getStatus(), UserStatus.BANNED.getCode())
                && (profile.getBanExpireAt() == null || profile.getBanExpireAt().isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))) {
            throw ContractProblemException.forbidden("无权限访问");
        }
    }

    /**
     * 获取当前登录用户资料。
     */
    public CurrentProfile getCurrentProfile() {
        long start = System.currentTimeMillis();
        Long userId = requireUserId();
        log.debug("[UserProfiles.getCurrentProfile][开始] userId={}", userId);

        CurrentProfile profile = mapping.toCurrentProfile(
                userProfileMapper.selectById(userId));
        if (profile == null) {
            log.warn("[UserProfiles.getCurrentProfile][用户不存在] userId={}", userId);
            throw ContractProblemException.notFound("用户不存在");
        }

        log.debug("[UserProfiles.getCurrentProfile][完成] userId={}, costMs={}", userId, System.currentTimeMillis() - start);
        return profile;
    }

    /**
     * 更新当前登录用户资料。
     */
    @Transactional(propagation = Propagation.NEVER)
    public CurrentProfile updateCurrentProfile(ProfileUpdateCommand command) {
        if (command == null) {
            throw ContractProblemException.conflict("conflict", "请求参数不能为空");
        }

        Long userId = requireUserId();
        log.debug("[UserProfiles.updateCurrentProfile][开始] userId={}", userId);

        if (!hasAnyProfileUpdateField(command)) {
            throw ContractProblemException.badRequest("没有可更新的资料字段");
        }

        UserProfile existingProfile = userProfileMapper.selectById(userId);
        if (existingProfile == null) {
            throw ContractProblemException.notFound("用户不存在");
        }
        assertProfileAllowed(existingProfile);
        var candidate = preparation.prepare(userId, command, existingProfile);

        // No candidate has been written. Lock only during validation and final local commit.
        return new TransactionTemplate(transactionManager).execute(status -> {
            UserProfile current = userProfileMapper.selectProfileForUpdate(userId);
            if (current == null) throw ContractProblemException.notFound("用户不存在");
            assertProfileAllowed(current);
            if (!Objects.equals(current.getProfileRevision(), existingProfile.getProfileRevision())) {
                throw ProfileSafetyCheckService.unavailable();
            }
            try {
                mediaService.bindPendingUploads(TargetType.USER, userId, candidate.uploads());
            } catch (ContractProblemException invalidReference) {
                throw invalidProfile(command.getAvatarObjectKey() != null ? "/avatarObjectKey" : "/backgroundObjectKey",
                        "INVALID_REFERENCE", "媒体引用不可用");
            }
            if (userProfileMapper.updateCheckedProfile(userId, current.getProfileRevision(), candidate.changes()) != 1) {
                throw ProfileSafetyCheckService.unavailable();
            }
            afterCommit(() -> {
                try {
                    evictUserProfileCache(userId);
                } catch (RuntimeException failure) {
                    log.error("[UserProfiles.updateCurrentProfile] 缓存失效失败，等待 TTL，userId={}", userId, failure);
                }
            });
            UserProfile saved = requireProfile(userId);
            Set<String> retainedKeys = new HashSet<>(Arrays.asList(saved.getAvatarObjectKey(), saved.getBackgroundObjectKey(),
                    saved.getAvatarSnapshotKey(), saved.getBackgroundSnapshotKey()));
            mediaService.deleteObjectsAfterCommit(candidate.replacedKeys().stream().filter(key -> !retainedKeys.contains(key)).toList(),
                    TargetType.USER, userId);
            return mapping.toCurrentProfile(saved);
        });
    }

    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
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

    private boolean hasAnyProfileUpdateField(ProfileUpdateCommand command) {
        return command.getNickname() != null
                || command.getAvatarUrl() != null
                || command.getAvatarObjectKey() != null
                || command.getBackgroundUrl() != null
                || command.getBackgroundObjectKey() != null
                || command.getBio() != null
                || command.getGender() != null;
    }

    private void evictUserProfileCache(Long userId) {
        redisService.delete(RedisKeyConstant.userAuthProfile(userId));
        redisService.delete(RedisKeyConstant.userPublicProfile(userId));
        redisService.delete(RedisKeyConstant.userSimpleProfile(userId));
    }
}
