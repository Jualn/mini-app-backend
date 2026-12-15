package cn.jualn.miniapp.module.authorization.service.access;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;

import java.time.LocalDateTime;

/** Gives the migration fixture access to the same-snapshot reader without widening its production API. */
public final class RbacAuthorizationReaderFixture {
    private RbacAuthorizationReaderFixture() {}

    public static Decision readCurrent(RbacAuthorizationReader reader, long userId, LocalDateTime evaluatedAt) {
        return reader.readCurrent(userId, evaluatedAt);
    }
}
