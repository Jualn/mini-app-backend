package cn.jualn.miniapp.module.user.service.account;

import lombok.Builder;

/** The authorized target and reason are fixed through commit and subsequent session cleanup. */
@Builder
public record AccountRestrictionCommand(Long operatorId, Long targetUserId, String reason, Integer durationDays) {}
