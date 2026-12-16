package cn.jualn.miniapp.module.user.service.account;

import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacGovernanceService;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Administrative restrictions share one ROOT guard, account lock and audit protocol. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountRestrictions {
    private final UserProfileMapper userProfileMapper;
    private final UserAccountService accounts;
    private final RbacGovernanceService rootGuard;
    private final CurrentAuthorization authorization;
    private final AdminAuditJournal managementAudit;

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void muteUser(AccountRestrictionCommand command) {
        authorizeAccountChange(command);
        changeRestriction(command, UserStatus.MUTED, Set.of(UserStatus.NORMAL));
        recordOperation(command, "muteAdminAccount");
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void banUser(AccountRestrictionCommand command) {
        authorizeAccountChange(command);
        changeRestriction(command, UserStatus.BANNED, Set.of(UserStatus.NORMAL, UserStatus.MUTED));
        if (userProfileMapper.invalidateSessions(command.targetUserId()) != 1)
            throw ContractProblemException.conflict("conflict","数据状态冲突");
        recordOperation(command, "banAdminAccount");
        afterCommit(() -> {
            try {
                StpUtil.kickout(command.targetUserId());
            } catch (RuntimeException e) {
                log.error("[AccountRestrictions.banUser][会话下线失败] targetUserId={}", command.targetUserId(), e);
            }
        });
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void restoreUser(AccountRestrictionCommand command) {
        authorizeAccountChange(command);
        UserProfile target = requireManageableUser(command);
        managementAudit.confirmed(command.operatorId(), "restoreAdminAccount", "USER", target.getId().toString());
        UserStatus currentStatus = accounts.currentStatus(target.getId());
        if (currentStatus == UserStatus.NORMAL) {
            throw ContractProblemException.conflict("conflict", "用户当前没有生效中的限制");
        }

        int updated = userProfileMapper.update(null,
                new LambdaUpdateWrapper<UserProfile>()
                        .set(UserProfile::getStatus, UserStatus.NORMAL.getCode())
                        .set(UserProfile::getBanReason, null)
                        .set(UserProfile::getBanExpireAt, null)
                        .eq(UserProfile::getId, target.getId())
                        .in(UserProfile::getStatus,
                                UserStatus.MUTED.getCode(), UserStatus.BANNED.getCode())
                        .isNull(UserProfile::getDeletedAt));
        if (updated == 0) {
            throw ContractProblemException.conflict("conflict", "用户状态已变化，请刷新后重试");
        }
        accounts.evictUserProfileCache(target.getId());
        recordOperation(command, "restoreAdminAccount");
        log.info("[AccountRestrictions.restoreUser][完成] operatorId={}, targetUserId={}",
                command.operatorId(), target.getId());
    }

    private void changeRestriction(
            AccountRestrictionCommand command,
            UserStatus targetStatus,
            Set<UserStatus> allowedCurrentStatuses) {
        UserProfile target = requireManageableUser(command);
        managementAudit.confirmed(command.operatorId(), targetStatus == UserStatus.MUTED ? "muteAdminAccount" : "banAdminAccount", "USER", target.getId().toString());
        UserStatus currentStatus = accounts.currentStatus(target.getId());
        if (!allowedCurrentStatuses.contains(currentStatus)) {
            throw ContractProblemException.conflict("conflict", "用户当前状态不允许此操作");
        }

        LocalDateTime expireAt = command.durationDays() == null
                ? null
                : LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusDays(command.durationDays());
        int updated = userProfileMapper.update(null,
                new LambdaUpdateWrapper<UserProfile>()
                        .set(UserProfile::getStatus, targetStatus.getCode())
                        .set(UserProfile::getBanReason, command.reason())
                        .set(UserProfile::getBanExpireAt, expireAt)
                        .eq(UserProfile::getId, target.getId())
                        .eq(UserProfile::getStatus, currentStatus.getCode())
                        .isNull(UserProfile::getDeletedAt));
        if (updated == 0) {
            throw ContractProblemException.conflict("conflict", "用户状态已变化，请刷新后重试");
        }
        accounts.evictUserProfileCache(target.getId());
        log.info("[AccountRestrictions.changeRestriction][完成] operatorId={}, targetUserId={}, status={}, expireAt={}",
                command.operatorId(), target.getId(), targetStatus, expireAt);
    }

    private void validateRestrictionCommand(AccountRestrictionCommand command) {
        if (command == null || command.operatorId() == null || command.targetUserId() == null) {
            throw ContractProblemException.conflict("conflict", "处置参数不能为空");
        }
        if (!StringUtils.hasText(command.reason()) || command.reason().length() > 255) {
            throw ContractProblemException.conflict("conflict", "处置原因不能为空且不能超过255字");
        }
        if (command.durationDays() != null && command.durationDays() <= 0) {
            throw ContractProblemException.conflict("conflict", "限制天数必须大于0");
        }
    }

    private void authorizeAccountChange(AccountRestrictionCommand command) {
        validateRestrictionCommand(command);
        authorization.requirePlatform(command.operatorId(), "USER", "USER_ACCOUNT_GOVERN", "user:read", "user:manage");
        rootGuard.protectAccountChange(command.operatorId(), command.targetUserId());
    }

    private UserProfile requireManageableUser(AccountRestrictionCommand command) {
        if (Objects.equals(command.operatorId(), command.targetUserId())) {
            throw ContractProblemException.forbidden("不能处置当前管理员账号");
        }
        UserProfile target = userProfileMapper.selectById(command.targetUserId());
        if (target == null) {
            throw ContractProblemException.notFound("用户不存在");
        }
        return target;
    }

    private void recordOperation(AccountRestrictionCommand command, String operation) {
        managementAudit.operation(UUID.randomUUID().toString(), command.operatorId(), operation, "USER",
                String.valueOf(command.targetUserId()), LocalDateTime.now(ZoneOffset.UTC));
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
}
