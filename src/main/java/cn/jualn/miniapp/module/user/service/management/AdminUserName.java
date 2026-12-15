package cn.jualn.miniapp.module.user.service.management;

/**
 * One result for each requested account. The requested ID can be opaque; a readable account may have no display name.
 */
public record AdminUserName(String userId, Outcome outcome, String name) {
    public enum Outcome {
        READABLE, UNAVAILABLE, DEPENDENCY_FAILURE, INTERNAL_FAILURE
    }
}
