package cn.jualn.miniapp.module.admin.operation.web;

import cn.jualn.miniapp.module.admin.operation.service.history.AdminAuditPage;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminAuditPageResponse(List<JsonNode> items, String nextCursor, List<Coverage> coverage) {
    public record Coverage(String source, String status, String availableSince) {}

    static AdminAuditPageResponse from(AdminAuditPage page) {
        return new AdminAuditPageResponse(page.items(), page.nextCursor(), page.coverage().stream()
                .map(c -> new Coverage(c.source(), c.status(), c.availableSince())).toList());
    }
}
