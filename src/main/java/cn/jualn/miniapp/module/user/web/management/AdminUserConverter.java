package cn.jualn.miniapp.module.user.web.management;

import cn.jualn.miniapp.common.web.AdminNamesVO;
import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.common.web.NameReadResult;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.service.management.AdminUserDetail;
import cn.jualn.miniapp.module.user.service.management.AdminUserListItem;
import cn.jualn.miniapp.module.user.service.management.AdminUserPage;
import cn.jualn.miniapp.module.user.service.management.AdminUserQuery;
import cn.jualn.miniapp.module.user.service.account.AccountRestrictionCommand;
import cn.jualn.miniapp.module.user.service.management.AdminUserName;
import org.springframework.stereotype.Component;

@Component
public class AdminUserConverter {

    public AdminNamesVO.UserItem toNameItem(AdminUserName result) {
        var wire = switch (result.outcome()) {
            case READABLE -> new NameReadResult(result.userId(), "READY", result.name(), null);
            case UNAVAILABLE -> new NameReadResult(result.userId(), "UNAVAILABLE", null, null);
            case DEPENDENCY_FAILURE -> new NameReadResult(result.userId(), "ERROR", null,
                    new AdminQuery.Problem("/problems/service-unavailable", 503, "Read unavailable"));
            case INTERNAL_FAILURE -> new NameReadResult(result.userId(), "ERROR", null,
                    new AdminQuery.Problem("/problems/internal-error", 500, "Read failed"));
        };
        return AdminNamesVO.user(wire);
    }

    public AccountRestrictionCommand toRestrictionCommand(
            Long operatorId,
            Long targetUserId,
            AdminUserRestrictionRequest request) {
        return AccountRestrictionCommand.builder()
                .operatorId(operatorId)
                .targetUserId(targetUserId)
                .reason(request.getReason().trim())
                .durationDays(request.getDurationDays())
                .build();
    }

    public AdminUserQuery toQuery(AdminUserPageRequest query) {
        return AdminUserQuery.builder()
                .keyword(trimToNull(query.getKeyword()))
                .managementKind(trimToNull(query.getManagementKind()))
                .dutyCode(trimToNull(query.getDutyCode()))
                .status(toStatus(query.getStatus()))
                .deactivated("deactivated".equals(query.getStatus()))

                .sort(query.getSort())
                .cursor(query.getCursor())
                .pageSize(query.getPageSize())
                .build();
    }

    public AdminUserPageResponse toPageResponse(AdminUserPage page) {
        return AdminUserPageResponse.builder()
                .items(page.getItems().stream().map(this::toListResponse).toList())
                .summary(AdminUserSummaryResponse.builder()
                        .total(page.getSummary().getTotal())
                        .active(page.getSummary().getActive())
                        .muted(page.getSummary().getMuted())
                        .banned(page.getSummary().getBanned())
                        .administrators(page.getSummary().getAdministrators())
                        .deactivated(page.getSummary().getDeactivated())
                        .build())
                .hasMore(page.getHasMore())
                .nextCursor(page.getNextCursor())
                .pageSize(page.getPageSize())
                .build();
    }

    public AdminUserDetailResponse toDetailResponse(AdminUserDetail detail) {
        return AdminUserDetailResponse.builder()
                .id(detail.getId().toString()).management(detail.getManagement())
                .nickname(detail.getNickname())
                .avatarUrl(detail.getAvatarUrl())
                .bio(detail.getBio())
                .gender(toGender(detail.getGender()))
                .openidMasked(maskIdentifier(detail.getOpenid()))
                .unionidLinked(detail.getUnionidLinked())

                .status(toStatusCode(detail.getStatus(), detail.getDeactivated()))
                .restrictionReason(detail.getRestrictionReason())
                .restrictionExpiresAt(detail.getRestrictionExpiresAt())
                .agreement(AdminUserDetailResponse.Agreement.builder()
                        .version(detail.getAgreementVersion())
                        .agreedAt(detail.getAgreementAgreedAt())
                        .build())
                .lastLoginAt(detail.getLastLoginAt())
                .createdAt(detail.getCreatedAt())
                .updatedAt(detail.getUpdatedAt())
                .deactivatedAt(detail.getDeactivatedAt())
                .build();
    }

    private AdminUserListResponse toListResponse(AdminUserListItem item) {
        return AdminUserListResponse.builder()
                .id(item.getId().toString()).management(item.getManagement())
                .nickname(item.getNickname())
                .avatarUrl(item.getAvatarUrl())

                .status(toStatusCode(item.getStatus(), item.getDeactivated()))
                .restrictionReason(item.getRestrictionReason())
                .restrictionExpiresAt(item.getRestrictionExpiresAt())
                .agreementVersion(item.getAgreementVersion())
                .lastLoginAt(item.getLastLoginAt())
                .createdAt(item.getCreatedAt())
                .deactivatedAt(item.getDeactivatedAt())
                .build();
    }

    private Integer toStatus(String status) {
        if (status == null || "deactivated".equals(status)) {
            return null;
        }
        return switch (status) {
            case "normal" -> UserStatus.NORMAL.getCode();
            case "muted" -> UserStatus.MUTED.getCode();
            case "banned" -> UserStatus.BANNED.getCode();
            default -> null;
        };
    }

    private String toStatusCode(UserStatus status, Boolean deactivated) {
        if (Boolean.TRUE.equals(deactivated)) {
            return "deactivated";
        }
        return switch (status) {
            case NORMAL -> "normal";
            case MUTED -> "muted";
            case BANNED -> "banned";
        };
    }

    private String toGender(Integer gender) {
        if (gender == null || gender == 0) {
            return "unknown";
        }
        return gender == 1 ? "male" : "female";
    }

    private String maskIdentifier(String value) {
        if (value == null || value.length() <= 8) {
            return value == null ? null : "***";
        }
        return value.substring(0, 4) + "***" + value.substring(value.length() - 4);
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
