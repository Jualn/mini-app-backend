package cn.jualn.miniapp.module.admin.operation.service;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.admin.operation.mapper.AdminAuditMapper;
import cn.jualn.miniapp.module.admin.operation.mapper.AdminAuditRow;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;

import static cn.jualn.miniapp.module.admin.operation.service.AuditTime.wire;

/**
 * Single append and transition protocol. The journal owns the mandatory transaction;
 * the guard, dependency walk and immutable expiry records must stay inside it.
 */
@RequiredArgsConstructor
final class RecordedAuditFacts {
    private final AdminAuditMapper mapper;
    private final AuditFactJson facts;

    void expireRecordedFacts(LocalDateTime now) {
        if (mapper.lock() == null) throw new IllegalStateException("Missing audit guard");
        for (var row : mapper.expiryCandidates(now)) {
            var original = facts.decode(row.getPayload());
            var value = original.path("after").get("expiresAt");
            if (value == null || value.isNull()) continue;
            var expiry = PlatformTime.fromApiToUtc(java.time.OffsetDateTime.parse(value.asText()));
            if (expiry.isAfter(now)) continue;
            var primary = original.path("relatedRecords").get(0);
            if (primary == null) throw new IllegalStateException("Missing audit reference");
            transition(row, original, "EXPIRE", expiry, "expiry:" + row.getId(), now, null);
        }
    }

    void invalidateDependents(String kind, String id, String cause, LocalDateTime now) {
        for (var row : mapper.dependent(kind, id)) {
            var original = facts.decode(row.getPayload());
            // A dependent source can be invalidated once. Later rebinding cannot revive this source.
            transition(row, original, "INVALIDATE", now, "source:" + row.getId(), now, cause);
        }
    }

    private void transition(AdminAuditRow row, JsonNode original, String action, LocalDateTime effective, String identity, LocalDateTime recorded, String cause) {
        String event = "D:" + identity;
        if (mapper.exists(event) > 0 || mapper.exists("D:source:" + row.getId()) > 0 || mapper.exists("D:expiry:" + row.getId()) > 0)
            return;
        var primary = original.path("relatedRecords").get(0);
        if (primary == null) throw new IllegalStateException("Missing audit reference");
        var state = original.path("after").deepCopy();
        ((ObjectNode) state).put("status", "EXPIRE".equals(action) ? "EXPIRED" : "SOURCE_INVALIDATED");
        AdminAuditRow next = row(event, "DUTY", row.getSource(), row.getOperation(), 0, row.getTargetType(), row.getTargetId(), recorded);
        next.setTargetUser(row.getTargetUser());
        next.setTargetPerson(row.getTargetPerson());
        ObjectNode body = ((ObjectNode) original).deepCopy();
        body.put("eventId", event);
        body.put("action", action);
        body.put("recordedAt", wire(recorded));
        body.put("effectiveAt", wire(effective));
        body.set("actor", facts.actor(0));
        body.set("before", original.path("after"));
        body.set("after", state);
        body.put("reason", "EXPIRE".equals(action) ? "Recorded source reached its fixed expiry" : "Recorded dependency ended; original source is not restored");
        if (cause != null) ((ArrayNode) body.get("relatedRecords")).add(facts.tree(new AuditReference("AUDIT_EVENT", cause)));
        append(next, body);
        invalidateDependents(primary.path("kind").asText(), primary.path("id").asText(), next.getId(), recorded);
    }

    static AdminAuditRow row(String id, String kind, String source, String op, long actor, String type, String target, LocalDateTime utc) {
        AdminAuditRow r = new AdminAuditRow();
        r.setId(id);
        r.setKind(kind);
        r.setSource(source);
        r.setOperation(op);
        r.setActorUser(actor == 0 ? null : Long.toString(actor));
        r.setTargetType(type);
        r.setTargetId(target);
        r.setRecordedAt(utc);
        r.setResult("SUCCEEDED");
        return r;
    }

    void append(AdminAuditRow row, JsonNode body) {
        if (mapper.lock() == null) throw new IllegalStateException("Missing audit guard");
        row.setPayload(body.toString());
        if (mapper.insert(row) != 1) throw new IllegalStateException("Audit acceptance failed");
    }
}
