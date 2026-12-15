package cn.jualn.miniapp.module.points.mapper;

import java.time.LocalDateTime;

public record PointsAuthorizationAudit(long actorUserId,long targetUserId,String operationName,long applicationId,Long ledgerId,
        String requestKey,String txContextId,long authorityEpoch,LocalDateTime evaluatedAt,LocalDateTime checkedAt,String policySource) {}
