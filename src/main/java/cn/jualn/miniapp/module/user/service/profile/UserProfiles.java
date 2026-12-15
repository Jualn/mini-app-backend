package cn.jualn.miniapp.module.user.service.profile;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.service.candidate.ProfileSafetyCheckService;
import cn.jualn.miniapp.module.media.model.ProfileMediaSnapshot;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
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
import java.util.*;

/** Personal and effective profiles share the same safety checks and locked final update. */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserProfiles {
    private final UserProfileMapper userProfileMapper;
    private final UserWechatIdentityService identities;
    private final RedisService redisService;
    private final ProfileMapping mapping;
    private final MediaService mediaService;
    private final ProfileSafetyCheckService profileSafety;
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

        CurrentProfile profileBO = mapping.toCurrentProfile(
                userProfileMapper.selectById(userId));
        if (profileBO == null) {
            log.warn("[UserProfiles.getCurrentProfile][用户不存在] userId={}", userId);
            throw ContractProblemException.notFound("用户不存在");
        }

        log.debug("[UserProfiles.getCurrentProfile][完成] userId={}, costMs={}", userId, System.currentTimeMillis() - start);
        return profileBO;
    }

    /**
     * 更新当前登录用户资料。
     */
    @Transactional(propagation = Propagation.NEVER)
    public CurrentProfile updateCurrentProfile(ProfileUpdateCommand bo) {
        if (bo == null) {
            throw ContractProblemException.conflict("conflict", "请求参数不能为空");
        }

        Long userId = requireUserId();
        log.debug("[UserProfiles.updateCurrentProfile][开始] userId={}", userId);

        if (!hasAnyProfileUpdateField(bo)) {
            throw ContractProblemException.badRequest("没有可更新的资料字段");
        }

        UserProfile existingProfile = userProfileMapper.selectById(userId);
        if (existingProfile == null) {
            throw ContractProblemException.notFound("用户不存在");
        }
        assertProfileAllowed(existingProfile);
        validateProfileFields(bo);
        List<String> removedObjectKeys = normalizeProfileMediaUpdate(bo, existingProfile);
        List<String> newObjectKeys = new ArrayList<>(2);
        collectNewObjectKey(newObjectKeys, existingProfile.getAvatarObjectKey(), bo.getAvatarObjectKey());
        collectNewObjectKey(newObjectKeys, existingProfile.getBackgroundObjectKey(), bo.getBackgroundObjectKey());
        UserProfile profile = mapping.toEntity(bo);
        if (bo.getAvatarObjectKey() != null && !Objects.equals(bo.getAvatarObjectKey(), existingProfile.getAvatarObjectKey())) {
            var snapshot = prepareProfileSnapshot(bo.getAvatarObjectKey(), "/avatarObjectKey");
            newObjectKeys.remove(bo.getAvatarObjectKey());
            profile.setAvatarSnapshotKey(snapshot.objectKey());
            profile.setAvatarUrl(snapshot.url());
            newObjectKeys.add(snapshot.objectKey());
            if (existingProfile.getAvatarSnapshotKey() != null) removedObjectKeys.add(existingProfile.getAvatarSnapshotKey());
        } else {
            profile.setAvatarSnapshotKey(existingProfile.getAvatarSnapshotKey());
            if (bo.getAvatarObjectKey() != null) profile.setAvatarUrl(existingProfile.getAvatarUrl());
        }
        if (bo.getBackgroundObjectKey() != null && !Objects.equals(bo.getBackgroundObjectKey(), existingProfile.getBackgroundObjectKey())) {
            var snapshot = prepareProfileSnapshot(bo.getBackgroundObjectKey(), "/backgroundObjectKey");
            newObjectKeys.remove(bo.getBackgroundObjectKey());
            profile.setBackgroundSnapshotKey(snapshot.objectKey());
            profile.setBackgroundUrl(snapshot.url());
            newObjectKeys.add(snapshot.objectKey());
            if (existingProfile.getBackgroundSnapshotKey() != null) removedObjectKeys.add(existingProfile.getBackgroundSnapshotKey());
        } else {
            profile.setBackgroundSnapshotKey(existingProfile.getBackgroundSnapshotKey());
            if (bo.getBackgroundObjectKey() != null) profile.setBackgroundUrl(existingProfile.getBackgroundUrl());
        }
        String openid = (bo.getNickname() != null || bo.getBio() != null) ? identities.getMiniOpenid(userId) : null;
        profileSafety.checkText(openid, bo.getNickname());
        profileSafety.checkText(openid, bo.getBio());
        if (bo.getAvatarObjectKey() != null && !Objects.equals(profile.getAvatarSnapshotKey(), existingProfile.getAvatarSnapshotKey())) {
            profileSafety.checkMedia(userId, AuditScene.USER_AVATAR, profile.getAvatarUrl());
        }
        if (bo.getBackgroundObjectKey() != null && !Objects.equals(profile.getBackgroundSnapshotKey(), existingProfile.getBackgroundSnapshotKey())) {
            profileSafety.checkMedia(userId, AuditScene.USER_BACKGROUND, profile.getBackgroundUrl());
        }

        // No candidate has been written. Lock only during validation and final local commit.
        return new TransactionTemplate(transactionManager).execute(status -> {
            UserProfile current = userProfileMapper.selectProfileForUpdate(userId);
            if (current == null) throw ContractProblemException.notFound("用户不存在");
            assertProfileAllowed(current);
            if (!Objects.equals(current.getProfileRevision(), existingProfile.getProfileRevision())) {
                throw ProfileSafetyCheckService.unavailable();
            }
            try {
                mediaService.bindPendingUploads(TargetType.USER, userId, newObjectKeys);
            } catch (ContractProblemException invalidReference) {
                throw invalidProfile(bo.getAvatarObjectKey() != null ? "/avatarObjectKey" : "/backgroundObjectKey",
                        "INVALID_REFERENCE", "媒体引用不可用");
            }
            if (userProfileMapper.updateCheckedProfile(userId, current.getProfileRevision(), profile) != 1) {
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
            mediaService.deleteObjectsAfterCommit(removedObjectKeys.stream().filter(key -> !retainedKeys.contains(key)).toList(),
                    TargetType.USER, userId);
            return mapping.toCurrentProfile(saved);
        });
    }

    private ProfileMediaSnapshot prepareProfileSnapshot(String key, String pointer) {
        try {
            return mediaService.prepareProfileSnapshot(key);
        } catch (ContractProblemException failure) {
            if (failure.getStatus().is5xxServerError()) {
                var problem=ProfileSafetyCheckService.unavailable();problem.initCause(failure);throw problem;
            }
            if(failure.getStatus()==org.springframework.http.HttpStatus.BAD_REQUEST
                    || failure.getStatus()==org.springframework.http.HttpStatus.CONFLICT
                    || "/problems/attachment-not-ready".equals(failure.getType()))
                throw invalidProfile(pointer,"INVALID_REFERENCE","媒体引用不可用");
            throw failure;
        }
    }

    private void validateProfileFields(ProfileUpdateCommand command) {
        validateProfileString(command.getNickname(), "/nickname", 10, true);
        validateProfileString(command.getBio(), "/bio", 200, false);
        validateProfileString(command.getAvatarObjectKey(), "/avatarObjectKey", 512, true);
        validateProfileString(command.getBackgroundObjectKey(), "/backgroundObjectKey", 512, true);
    }

    private void validateProfileString(String value, String pointer, int max, boolean nonBlank) {
        if (value != null && ((nonBlank && value.codePoints().noneMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c)))
                || value.codePointCount(0, value.length()) > max)) {
            throw invalidProfile(pointer, "INVALID", "字段为空白或长度超限");
        }
    }

    private ContractProblemException invalidProfile(String pointer, String code, String detail) {
        return ContractProblemException.validation(
                new ContractProblemException.Violation("body", pointer, code, detail));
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

    private boolean hasAnyProfileUpdateField(ProfileUpdateCommand bo) {
        return bo.getNickname() != null
                || bo.getAvatarUrl() != null
                || bo.getAvatarObjectKey() != null
                || bo.getBackgroundUrl() != null
                || bo.getBackgroundObjectKey() != null
                || bo.getBio() != null
                || bo.getGender() != null;
    }

    private List<String> normalizeProfileMediaUpdate(ProfileUpdateCommand bo, UserProfile existingProfile) {
        List<String> removedObjectKeys = new ArrayList<>(2);

        if (bo.getAvatarObjectKey() != null) {
            if (!StringUtils.hasText(bo.getAvatarObjectKey())) {
                throw ContractProblemException.conflict("conflict", "头像 objectKey 不能为空");
            }
            String objectKey = bo.getAvatarObjectKey().trim();
            bo.setAvatarObjectKey(objectKey);
            bo.setAvatarUrl(resolveProfileReference(objectKey, "/avatarObjectKey"));
            collectReplacedObjectKey(removedObjectKeys, existingProfile.getAvatarObjectKey(), objectKey);
        } else if (bo.getAvatarUrl() != null
                && !Objects.equals(bo.getAvatarUrl(), existingProfile.getAvatarUrl())) {
            throw ContractProblemException.conflict("conflict", "更新头像必须提交 objectKey");
        }

        if (bo.getBackgroundObjectKey() != null) {
            if (!StringUtils.hasText(bo.getBackgroundObjectKey())) {
                throw ContractProblemException.conflict("conflict", "背景图 objectKey 不能为空");
            }
            String objectKey = bo.getBackgroundObjectKey().trim();
            bo.setBackgroundObjectKey(objectKey);
            bo.setBackgroundUrl(resolveProfileReference(objectKey, "/backgroundObjectKey"));
            collectReplacedObjectKey(removedObjectKeys, existingProfile.getBackgroundObjectKey(), objectKey);
        } else if (bo.getBackgroundUrl() != null
                && !Objects.equals(bo.getBackgroundUrl(), existingProfile.getBackgroundUrl())) {
            throw ContractProblemException.conflict("conflict", "更新背景图必须提交 objectKey");
        }

        return removedObjectKeys;
    }

    private void collectReplacedObjectKey(List<String> removed, String previousKey, String nextKey) {
        if (StringUtils.hasText(previousKey) && !Objects.equals(previousKey, nextKey)) {
            removed.add(previousKey);
        }
    }

    private String resolveProfileReference(String objectKey, String pointer) {
        try {
            return mediaService.resolveOwnedUploadUrl(TargetType.USER, objectKey);
        } catch (ContractProblemException invalidReference) {
            throw invalidProfile(pointer, "INVALID_REFERENCE", "媒体引用不可用");
        }
    }

    private void collectNewObjectKey(List<String> added, String previousKey, String nextKey) {
        if (StringUtils.hasText(nextKey) && !Objects.equals(previousKey, nextKey)) {
            added.add(nextKey);
        }
    }

    private void evictUserProfileCache(Long userId) {
        redisService.delete(RedisKeyConstant.userAuthProfile(userId));
        redisService.delete(RedisKeyConstant.userPublicProfile(userId));
        redisService.delete(RedisKeyConstant.userSimpleProfile(userId));
    }
}
