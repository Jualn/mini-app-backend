package cn.jualn.miniapp.module.user.service.account;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.mapper.UserAuthRow;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;

/** Current account eligibility and session generation. Never authorizes from a profile cache. */
@Service
@RequiredArgsConstructor
public class UserAccountService {
    private final UserProfileMapper userProfileMapper;
    private final RedisService redisService;

    /** User-owned credential generation. Pre-upgrade credentials without a generation must
     * reauthenticate; otherwise historical failed kickouts could revive after restriction expiry. */
    public long sessionVersion(long userId) {
        Long version = userProfileMapper.selectSessionVersion(userId);
        if (version == null || version < 0) throw ContractProblemException.unauthorized("未登录或Token已过期");
        return version;
    }

    public void requireSessionVersion(long userId, Object claim) {
        long current = sessionVersion(userId);
        if (claim == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        String value = claim.toString();
        if (!Long.toString(current).equals(value)) throw ContractProblemException.unauthorized("未登录或Token已过期");
    }

    /** Read the effective restriction without normalizing it inside a caller's write transaction. */
    public boolean isAdminSessionRestricted(long userId) {
        var row = userProfileMapper.selectUserAuthRowByUserId(userId);
        if (row == null) return false;
        var status = checkedStatus(row);
        if (status != UserStatus.BANNED && status != UserStatus.MUTED) return false;
        return row.getBanExpireAt() == null
                || row.getBanExpireAt().isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE));
    }

    public static final String SESSION_VERSION = "accountSessionVersion";

    public UserStatus currentStatus(Long userId) {
        if (userId == null) throw ContractProblemException.badRequest("用户ID不能为空");
        var row = userProfileMapper.selectUserAuthRowByUserId(userId);
        if (row == null) throw ContractProblemException.notFound("用户不存在");
        return normalizeExpiredRestriction(row, checkedStatus(row));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void assertLoginAllowed(Long userId) {
        assertLoginAllowedInCurrentTransaction(userId);
    }

    public void assertLoginAllowedInCurrentTransaction(Long userId) {
        if (currentStatus(userId) == UserStatus.BANNED) {
            throw ContractProblemException.forbidden("账号已被封禁");
        }
    }

    public boolean canWriteCommunityContent(Long id) {
        return id != null && allowsCommunity(currentStatus(id));
    }

    public void assertCommunityContentAllowed(long id) {
        requireCommunity(currentStatus(id));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockCommunityWriter(long id) {
        var row = userProfileMapper.lockContentAccount(id);
        if (row == null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        var status = checkedStatus(row);
        if (row.getBanExpireAt() != null && !row.getBanExpireAt().isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE))) {
            status = UserStatus.NORMAL;
        }
        requireCommunity(status);
    }

    private boolean allowsCommunity(UserStatus status) {
        return status != UserStatus.MUTED && status != UserStatus.BANNED;
    }

    private void requireCommunity(UserStatus status) {
        if (!allowsCommunity(status)) throw ContractProblemException.accountContentRestricted(status.name());
    }

    public void assertContentCreationAllowed(Long userId) {
        UserStatus status = currentStatus(userId);
        if (status == UserStatus.BANNED) {
            throw ContractProblemException.forbidden("账号已被封禁");
        }
        if (status == UserStatus.MUTED) {
            throw ContractProblemException.forbidden("账号已被禁言");
        }
    }

    private UserStatus normalizeExpiredRestriction(UserAuthRow auth, UserStatus status) {
        LocalDateTime expireAt = auth.getBanExpireAt();
        if (status == UserStatus.NORMAL
                || expireAt == null
                || expireAt.isAfter(LocalDateTime.now(TimeConfig.BUSINESS_ZONE))) {
            return status;
        }

        int updated = userProfileMapper.update(null,
                new LambdaUpdateWrapper<UserProfile>()
                        .set(UserProfile::getStatus, UserStatus.NORMAL.getCode())
                        .set(UserProfile::getBanReason, null)
                        .set(UserProfile::getBanExpireAt, null)
                        .eq(UserProfile::getId, auth.getId())
                        .eq(UserProfile::getStatus, status.getCode())
                        .le(UserProfile::getBanExpireAt, LocalDateTime.now(TimeConfig.BUSINESS_ZONE))
                        .isNull(UserProfile::getDeletedAt));
        evictUserProfileCache(auth.getId());
        if (updated > 0) return UserStatus.NORMAL;

        var latest = userProfileMapper.selectUserAuthRowByUserId(auth.getId());
        if (latest == null) throw ContractProblemException.notFound("用户不存在");
        return checkedStatus(latest);
    }

    private UserStatus checkedStatus(UserAuthRow row) {
        if (row.getStatus() == null || Arrays.stream(UserStatus.values())
                .noneMatch(status -> status.getCode() == row.getStatus())) {
            throw ContractProblemException.serviceUnavailable("当前账号状态无法确认");
        }
        return UserStatus.fromCode(row.getStatus());
    }

    void evictUserProfileCache(Long userId) {
        redisService.delete(RedisKeyConstant.userAuthProfile(userId));
        redisService.delete(RedisKeyConstant.userPublicProfile(userId));
        redisService.delete(RedisKeyConstant.userSimpleProfile(userId));
    }
}
