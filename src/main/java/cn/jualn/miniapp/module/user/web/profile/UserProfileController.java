package cn.jualn.miniapp.module.user.web.profile;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.service.profile.EffectiveProfile;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import cn.jualn.miniapp.module.user.service.profile.UserProfiles;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/** Public display, current account and effective profiles retain their distinct wire formats. */
@Validated
@RestController
@RequestMapping("/v1/users")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfiles profiles;
    private final PublicProfiles directory;
    private final UserConverter userConverter;

    @GetMapping("/me/profile")
    public ResponseEntity<EffectiveProfileResponse> getMyProfile() {
        return effectiveResponse(profiles.getEffectiveProfile(null));
    }

    @GetMapping("/{userId}/profile")
    public ResponseEntity<EffectiveProfileResponse> getUserProfile(
            @PathVariable String userId) {
        Long id;
        try {
            id = Long.valueOf(userId);
        } catch (NumberFormatException invalid) {
            throw ContractProblemException.notFound("User not found");
        }
        return effectiveResponse(profiles.getEffectiveProfile(id));
    }

    @PostMapping("/me/profile")
    public ResponseEntity<EffectiveProfileResponse> updateMyProfile(
            @RequestBody EffectiveProfileUpdateRequest request) {
        return effectiveResponse(profiles.updateEffectiveProfile(request.toCommand()));
    }

    private ResponseEntity<EffectiveProfileResponse> effectiveResponse(
            EffectiveProfile profile) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new EffectiveProfileResponse(String.valueOf(profile.getUserId()),
                        profile.getNickname(), profile.getAvatarUrl(), profile.getBackgroundUrl(), profile.getBio()));
    }

    /**
     * 获取当前登录用户资料。
     *
     * @return 当前用户资料
     */
    @SaCheckLogin
    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getCurrentProfile() {
        return ResponseEntity.ok(userConverter.toResponse(profiles.getCurrentProfile()));
    }

    /**
     * 获取用户公开资料。
     *
     * @param userId 目标用户 ID
     * @return 用户公开资料
     */
    @GetMapping("/public/{userId}")
    public ResponseEntity<UserPublicProfileResponse> getPublicProfile(@PathVariable @NotNull Long userId) {
        return ResponseEntity.ok(userConverter.toPublicResponse(directory.getPublicProfile(userId)));
    }

    /**
     * 更新当前登录用户资料。
     *
     * @param req 资料更新请求
     * @return 更新结果
     */
    @PutMapping("/me")
    public ResponseEntity<UserProfileResponse> updateCurrentProfile(@Valid @RequestBody UserProfileUpdateRequest req) {
        return ResponseEntity.ok(userConverter.toResponse(profiles.updateCurrentProfile(userConverter.toCommand(req))));
    }
}
