package cn.jualn.miniapp.module.admin.operation.service.history;

import java.time.LocalDateTime;

/** Component names and order participate in the existing cursor binding digest. */
public record AdminAuditQuery(String kind, long actor, LocalDateTime after, LocalDateTime before,
        String person, String user, String source, String actorUser, String operation,
        String targetType, String targetId, String result, int size) {}
