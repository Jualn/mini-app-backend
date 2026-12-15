package cn.jualn.miniapp.module.user.service.management;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.common.web.NameRow;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.user.bo.AccountManagement;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Directory and grant projections are resolved together in the original read snapshot. */
@Service
@RequiredArgsConstructor
public class AdminUserQueries {
    private final UserProfileMapper userProfileMapper;
    private final CurrentAuthorization authorization;
    private final RbacAuthorizationReader managementReader;

    private void requireRead() {
        authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "USER", "user:read");
    }

    private Map<Long, AccountManagement> managementDirectory() {
        return managementReader.managementDirectory().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> AccountManagement.from(entry.getValue())));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminUserPage pageAdminUsers(AdminUserQuery query) {
        requireRead();

        var management = managementDirectory();
        String kind = query.getManagementKind();
        if (kind != null && !Set.of("ROOT", "DUTY", "DELEGATION", "NONE").contains(kind)) {
            throw ContractProblemException.conflict("conflict", "操作不合法");
        }
        // NONE must also include ordinary accounts absent from the effective grant directory.
        boolean none = "NONE".equals(kind);
        var excluded = none ? management.entrySet().stream().filter(e -> e.getValue().canUseAdmin())
                .map(Map.Entry::getKey).toList() : List.<Long>of();
        List<Long> allowed = null;
        if (query.getDutyCode() != null || kind != null && !none) {
            allowed = management.entrySet().stream().filter(e -> kind == null
                            || (none ? !e.getValue().canUseAdmin() : e.getValue().managementKinds().contains(kind)))
                    .filter(e -> query.getDutyCode() == null || e.getValue().dutyCodes().contains(query.getDutyCode()))
                    .map(Map.Entry::getKey).toList();
        }
        int pageSize = query.getPageSize() == null ? 20 : query.getPageSize();
        String sort = query.getSort() == null ? "latest-login" : query.getSort();
        Long lastId = AdminIdCursorCodec.decode(query.getCursor(), sort);
        List<AdminUserListRow> rows = userProfileMapper.selectAdminUserPage(
                query.getStatus(),
                query.getDeactivated(),
                allowed,
                excluded,
                query.getKeyword(),
                parseId(query.getKeyword()),
                sort,
                lastId,
                pageSize + 1);

        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        List<AdminUserListItem> items = rows.stream()
                .map(row -> toListItem(row, management.getOrDefault(row.getId(),
                        new AccountManagement(false, List.of(), List.of())))).toList();
        AdminUserSummary summary = summary(management.values().stream().filter(AccountManagement::canUseAdmin).count());
        return AdminUserPage.builder()
                .items(items)
                .summary(summary)
                .hasMore(hasMore)
                .nextCursor(items.isEmpty()
                        ? null
                        : AdminIdCursorCodec.encode(sort, items.get(items.size() - 1).getId()))
                .pageSize(pageSize)
                .build();
    }

    private AdminUserSummary summary(long administrators) {
        AdminUserSummaryRow summaryRow = userProfileMapper.selectAdminUserSummary();
        return AdminUserSummary.builder()
                .total(summaryRow == null ? 0L : summaryRow.getTotal())
                .active(summaryRow == null ? 0L : summaryRow.getActive())
                .muted(summaryRow == null ? 0L : summaryRow.getMuted())
                .banned(summaryRow == null ? 0L : summaryRow.getBanned())
                .administrators(administrators)
                .deactivated(summaryRow == null ? 0L : summaryRow.getDeactivated())
                .build();
    }

    public List<AdminUserName> adminUserNames(List<String> ids) {
        requireRead();
        try {
            var storedIds = ids.stream().map(AdminQuery::storedId).filter(java.util.Objects::nonNull).toList();
            var rows = storedIds.isEmpty() ? List.<NameRow>of() : userProfileMapper.selectAdminNames(storedIds);
            var names = rows.stream().collect(java.util.stream.Collectors.toMap(
                    NameRow::id, java.util.function.Function.identity()));
            return ids.stream().map(id -> {
                var row = names.get(id);
                String name = row == null || row.name() == null || row.name().isBlank() ? null : row.name();
                return new AdminUserName(id, row == null ? AdminUserName.Outcome.UNAVAILABLE : AdminUserName.Outcome.READABLE, name);
            }).toList();
        } catch (RuntimeException failure) {
            var problem = AdminQuery.problem(failure);
            var outcome = problem.status() == HttpStatus.SERVICE_UNAVAILABLE.value()
                    ? AdminUserName.Outcome.DEPENDENCY_FAILURE : AdminUserName.Outcome.INTERNAL_FAILURE;
            return ids.stream().map(id -> new AdminUserName(id, outcome, null)).toList();
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminUserDetail getAdminUserDetail(Long userId) {
        requireRead();

        if (userId == null) {
            throw ContractProblemException.badRequest("用户ID不能为空");
        }
        AdminUserDetailRow row = userProfileMapper.selectAdminUserDetail(userId);
        if (row == null) {
            throw ContractProblemException.notFound("用户不存在");
        }
        return AdminUserDetail.builder()
                .management(AccountManagement.from(managementReader.readInTransaction(row.getId())))
                .id(row.getId())
                .nickname(row.getNickname())
                .avatarUrl(row.getAvatarUrl())
                .bio(row.getBio())
                .gender(row.getGender())
                .openid(row.getOpenid())
                .unionidLinked(row.getUnionid() != null && !row.getUnionid().isBlank())

                .status(UserStatus.fromCode(row.getStatus()))
                .deactivated(row.getDeletedAt() != null)
                .restrictionReason(row.getBanReason())
                .restrictionExpiresAt(row.getBanExpireAt())
                .agreementVersion(row.getAgreementVersion())
                .agreementAgreedAt(row.getAgreementAgreedAt())
                .lastLoginAt(row.getLastLoginAt())
                .createdAt(row.getCreatedAt())
                .updatedAt(row.getUpdatedAt())
                .deactivatedAt(row.getDeletedAt())
                .build();
    }

    private AdminUserListItem toListItem(AdminUserListRow row, AccountManagement management) {
        return AdminUserListItem.builder()
                .management(management)
                .id(row.getId())
                .nickname(row.getNickname())
                .avatarUrl(row.getAvatarUrl())

                .status(UserStatus.fromCode(row.getStatus()))
                .deactivated(row.getDeletedAt() != null)
                .restrictionReason(row.getBanReason())
                .restrictionExpiresAt(row.getBanExpireAt())
                .agreementVersion(row.getAgreementVersion())
                .lastLoginAt(row.getLastLoginAt())
                .createdAt(row.getCreatedAt())
                .deactivatedAt(row.getDeletedAt())
                .build();
    }

    private Long parseId(String keyword) {
        if (keyword == null) {
            return null;
        }
        try {
            return Long.valueOf(keyword);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
