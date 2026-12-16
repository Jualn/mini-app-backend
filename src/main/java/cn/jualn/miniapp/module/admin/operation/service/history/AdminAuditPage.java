package cn.jualn.miniapp.module.admin.operation.service.history;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** Historical operation and duty events retain their recorded, source-specific payloads. */
public record AdminAuditPage(List<JsonNode> items, String nextCursor, List<Coverage> coverage) {
    public record Coverage(String source, String status, String availableSince) {}
}
