package cn.jualn.miniapp.module.user.service.profile;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.service.candidate.ProfileSafetyCheckService;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.media.model.ProfileMediaSnapshot;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.service.identity.MiniProgramIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Resolve owned media and check the exact candidate before taking the profile row lock. */
@Component
@RequiredArgsConstructor
public class ProfileCandidatePreparation {
    private final MiniProgramIdentity identities;
    private final ProfileMapping mapping;
    private final MediaService mediaService;
    private final ProfileSafetyCheckService profileSafety;

    record Candidate(UserProfile changes, List<String> uploads, List<String> replacedKeys) {}

    Candidate prepare(Long userId, ProfileUpdateCommand command, UserProfile existingProfile) {
        validateProfileFields(command);
        List<String> removedObjectKeys = normalizeProfileMediaUpdate(command, existingProfile);
        List<String> newObjectKeys = new ArrayList<>(2);
        collectNewObjectKey(newObjectKeys, existingProfile.getAvatarObjectKey(), command.getAvatarObjectKey());
        collectNewObjectKey(newObjectKeys, existingProfile.getBackgroundObjectKey(), command.getBackgroundObjectKey());
        UserProfile profile = mapping.toEntity(command);
        if (command.getAvatarObjectKey() != null && !Objects.equals(command.getAvatarObjectKey(), existingProfile.getAvatarObjectKey())) {
            var snapshot = prepareProfileSnapshot(command.getAvatarObjectKey(), "/avatarObjectKey");
            newObjectKeys.remove(command.getAvatarObjectKey());
            profile.setAvatarSnapshotKey(snapshot.objectKey());
            profile.setAvatarUrl(snapshot.url());
            newObjectKeys.add(snapshot.objectKey());
            if (existingProfile.getAvatarSnapshotKey() != null) removedObjectKeys.add(existingProfile.getAvatarSnapshotKey());
        } else {
            profile.setAvatarSnapshotKey(existingProfile.getAvatarSnapshotKey());
            if (command.getAvatarObjectKey() != null) profile.setAvatarUrl(existingProfile.getAvatarUrl());
        }
        if (command.getBackgroundObjectKey() != null && !Objects.equals(command.getBackgroundObjectKey(), existingProfile.getBackgroundObjectKey())) {
            var snapshot = prepareProfileSnapshot(command.getBackgroundObjectKey(), "/backgroundObjectKey");
            newObjectKeys.remove(command.getBackgroundObjectKey());
            profile.setBackgroundSnapshotKey(snapshot.objectKey());
            profile.setBackgroundUrl(snapshot.url());
            newObjectKeys.add(snapshot.objectKey());
            if (existingProfile.getBackgroundSnapshotKey() != null) removedObjectKeys.add(existingProfile.getBackgroundSnapshotKey());
        } else {
            profile.setBackgroundSnapshotKey(existingProfile.getBackgroundSnapshotKey());
            if (command.getBackgroundObjectKey() != null) profile.setBackgroundUrl(existingProfile.getBackgroundUrl());
        }
        String openid = (command.getNickname() != null || command.getBio() != null) ? identities.getMiniOpenid(userId) : null;
        profileSafety.checkText(openid, command.getNickname());
        profileSafety.checkText(openid, command.getBio());
        if (command.getAvatarObjectKey() != null && !Objects.equals(profile.getAvatarSnapshotKey(), existingProfile.getAvatarSnapshotKey())) {
            profileSafety.checkMedia(userId, AuditScene.USER_AVATAR, profile.getAvatarUrl());
        }
        if (command.getBackgroundObjectKey() != null && !Objects.equals(profile.getBackgroundSnapshotKey(), existingProfile.getBackgroundSnapshotKey())) {
            profileSafety.checkMedia(userId, AuditScene.USER_BACKGROUND, profile.getBackgroundUrl());
        }
        return new Candidate(profile, newObjectKeys, removedObjectKeys);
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

    static ContractProblemException invalidProfile(String pointer, String code, String detail) {
        return ContractProblemException.validation(
                new ContractProblemException.Violation("body", pointer, code, detail));
    }

    private List<String> normalizeProfileMediaUpdate(ProfileUpdateCommand command, UserProfile existingProfile) {
        List<String> removedObjectKeys = new ArrayList<>(2);

        if (command.getAvatarObjectKey() != null) {
            if (!StringUtils.hasText(command.getAvatarObjectKey())) {
                throw ContractProblemException.conflict("conflict", "头像 objectKey 不能为空");
            }
            String objectKey = command.getAvatarObjectKey().trim();
            command.setAvatarObjectKey(objectKey);
            command.setAvatarUrl(resolveProfileReference(objectKey, "/avatarObjectKey"));
            collectReplacedObjectKey(removedObjectKeys, existingProfile.getAvatarObjectKey(), objectKey);
        } else if (command.getAvatarUrl() != null
                && !Objects.equals(command.getAvatarUrl(), existingProfile.getAvatarUrl())) {
            throw ContractProblemException.conflict("conflict", "更新头像必须提交 objectKey");
        }

        if (command.getBackgroundObjectKey() != null) {
            if (!StringUtils.hasText(command.getBackgroundObjectKey())) {
                throw ContractProblemException.conflict("conflict", "背景图 objectKey 不能为空");
            }
            String objectKey = command.getBackgroundObjectKey().trim();
            command.setBackgroundObjectKey(objectKey);
            command.setBackgroundUrl(resolveProfileReference(objectKey, "/backgroundObjectKey"));
            collectReplacedObjectKey(removedObjectKeys, existingProfile.getBackgroundObjectKey(), objectKey);
        } else if (command.getBackgroundUrl() != null
                && !Objects.equals(command.getBackgroundUrl(), existingProfile.getBackgroundUrl())) {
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
}
