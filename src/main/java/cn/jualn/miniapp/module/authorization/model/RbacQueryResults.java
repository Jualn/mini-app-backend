package cn.jualn.miniapp.module.authorization.model;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Assignment;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Change;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;

import java.time.LocalDateTime;
import java.util.List;

/** 权限目录、任命与审计查询的结果快照。 */
public final class RbacQueryResults {
    private RbacQueryResults() {}

    public record Permission(String code, String description, List<String> namespaces, String assignmentPolicy) {}
    public record Role(String code, String name, List<String> permissionCodes, List<String> namespaces, String assignmentPolicy) {}
    public record Catalog(String version, List<Permission> permissions, List<Role> roles) {
    }

    public record AssignmentPage(long userId, String authorizationVersion, String catalogVersion,
                                   LocalDateTime evaluatedAt,
                                   List<Assignment> items, String nextCursor) {
    }

    public record Capabilities(Decision decision, LocalDateTime refreshAfter) {
    }

    public record AuditItem(Change change, Assignment before, Assignment after) {
    }

    public record AuditPage(List<AuditItem> items, String nextCursor) {
    }
}
