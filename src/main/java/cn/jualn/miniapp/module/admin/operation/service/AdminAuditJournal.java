package cn.jualn.miniapp.module.admin.operation.service;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.admin.operation.mapper.AdminAuditMapper;
import cn.jualn.miniapp.module.admin.operation.mapper.AdminAuditRow;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.admin.operation.service.AuditTime.wire;
import static cn.jualn.miniapp.module.admin.operation.service.RecordedAuditFacts.row;

/**
 * Accepts owner-confirmed facts in the owning transaction. Operation and derived duty events
 * remain ordered together; neither HTTP request bodies nor live grants are historical evidence.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class AdminAuditJournal {
    private final AdminAuditMapper mapper;
    private final ObjectMapper json;
    private final AuditFactJson facts;
    private final RecordedAuditFacts records;

    public AdminAuditJournal(AdminAuditMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
        this.facts = new AuditFactJson(json);
        this.records = new RecordedAuditFacts(mapper, facts);
    }

    public static LocalDateTime utcBusiness(LocalDateTime time) {
        return time.atZone(TimeConfig.BUSINESS_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    public void operation(String event, long actor, String op, String type, String target, LocalDateTime utc) {
        if (op != null && (op.contains(".") || op.startsWith("createMy") || op.startsWith("submitMy"))) return;
        if (op == null || target == null)
            throw new IllegalArgumentException("Audit requires canonical operation and confirmed target");
        var attempt = AdminAuditAttemptContext.confirmed(actor, op, type, target);
        if (attempt != null) attempt.successEvent = event;
        appendOperation(event, actor, op, type, target, utc, "SUCCEEDED", true);
    }

    public void confirmed(long actor, String operation, String type, String target) {
        AdminAuditAttemptContext.confirmed(actor, operation, type, target);
    }

    public void attemptResult(String event, long actor, String operation, String type, String target, String result) {
        appendOperation(event, actor, operation, type, target, LocalDateTime.now(ZoneOffset.UTC), result, false);
    }

    private void appendOperation(String event, long actor, String operation, String type, String target,
                                 LocalDateTime utc, String result, boolean ownerAccepted) {
        AdminAuditRow row = row("O:" + event, "OPERATION", operation, operation, actor, type, target, utc);
        row.setResult(result);
        ObjectNode body = json.createObjectNode();
        body.put("eventId", row.getId());
        body.put("occurredAt", wire(utc));
        body.set("actor", facts.actor(actor));
        body.put("operationId", operation);
        body.put("targetType", type);
        body.put("targetId", target);
        body.put("result", result);
        if (ownerAccepted)
            body.set("relatedRecords", json.valueToTree(List.of(new AuditReference("AUDIT_EVENT", row.getId()))));
        else body.set("relatedRecords", json.createArrayNode());
        records.append(row, body);
    }

    public void duty(String event, String group, long actor, String source, String action, String user, String person,
                     String recordKind, String recordId, JsonNode before, JsonNode after, LocalDateTime utc) {
        dutyWithReferences(event, group, actor, source, action, user, person, recordKind, recordId, before, after, utc, List.of());
    }

    public void dutyWithReferences(String event, String group, long actor, String source, String action, String user, String person,
                                   String recordKind, String recordId, JsonNode before, JsonNode after, LocalDateTime utc, List<AuditReference> dependencies) {
        AdminAuditRow row = row("D:" + event, "DUTY", source, source, actor, recordKind, recordId, utc);
        row.setTargetUser(user);
        row.setTargetPerson(person);
        ObjectNode body = json.createObjectNode();
        body.put("eventId", row.getId());
        body.put("changeGroupId", group);
        body.put("source", source);
        body.put("action", action);
        body.put("recordedAt", wire(utc));
        body.put("effectiveAt", wire(utc));
        body.set("actor", facts.actor(actor));
        if (user != null) body.put("targetUserId", user);
        if (person != null) body.put("targetPersonId", person);
        body.put("reason", "Reason retained by source owner; free text redacted");
        var references = new ArrayList<AuditReference>();
        references.add(new AuditReference(recordKind, recordId));
        references.addAll(dependencies);
        body.set("relatedRecords", json.valueToTree(references.stream().distinct().toList()));
        body.set("before", facts.state(before));
        body.set("after", facts.state(after));
        records.append(row, body);
        if (Set.of("REVOKE", "INVALIDATE", "EXPIRE").contains(action))
            records.invalidateDependents(recordKind, recordId, row.getId(), utc);
    }

    public void personFact(String event, String group, long actor, String operation, String aggregate, String resource, String person,
                           String before, String after, LocalDateTime utc) {
        operation(event, actor, operation, aggregate, resource, utc);
        var change = PersonAuditFacts.project(operation, aggregate, resource, before, after, facts);
        if (change == null) return;
        duty(event, group == null ? event : group, actor, change.source(), change.action(), change.user(), person,
                change.kind(), change.factId(), change.before(), change.after(), utc);
        if ("MEMBERSHIP".equals(change.source())) {
            var b = change.before();
            var a = change.after();
            var ended = new HashSet<>(b.findValuesAsText("membershipId"));
            ended.removeAll(a.findValuesAsText("membershipId"));
            for (String membership : ended) records.invalidateDependents("MEMBERSHIP_CHANGE", membership, "D:" + event, utc);
            var previous = PersonAuditFacts.memberships(b);
            var current = PersonAuditFacts.memberships(a);
            for (var entry : current.entrySet())
                if (!previous.containsKey(entry.getKey())) {
                    var member = entry.getValue();
                    var state = json.createObjectNode();
                    state.put("status", "ACTIVE");
                    state.put("membershipId", entry.getKey());
                    if (member.hasNonNull("validFrom")) state.set("validFrom", member.get("validFrom"));
                    if (member.has("validUntil")) state.set("expiresAt", member.get("validUntil"));
                    duty(event + ":" + entry.getKey(), group == null ? event : group, actor, "MEMBERSHIP", "GRANT", null, person, "MEMBERSHIP_CHANGE", entry.getKey(), null, state, utc);
                }
            for (var entry : previous.entrySet())
                if (!current.containsKey(entry.getKey())) {
                    var prior = json.createObjectNode();
                    prior.put("status", "ACTIVE");
                    prior.put("membershipId", entry.getKey());
                    var next = prior.deepCopy();
                    next.put("status", "ENDED");
                    duty(event + ":" + entry.getKey(), group == null ? event : group, actor, "MEMBERSHIP", "REVOKE", null, person, "MEMBERSHIP_CHANGE", entry.getKey(), prior, next, utc);
                }
        }
    }

    /** Stable authority facts needed by delegation audit, not a persistence projection. */
    public record DelegationAuditFacts(String id, long granteeUserId, String rootAssignmentId,
                                       LocalDateTime grantedAt, LocalDateTime expiresAt) {}

    public void delegation(DelegationAuditFacts authority,
                           List<UnifiedModels.Selection> ceilings,
                           List<UnifiedModels.Binding> bindings,
                           long actor, String event, String action, LocalDateTime at) {
        var state = json.createObjectNode();
        state.put("status", "ACTIVE");
        state.put("delegationAuthorityId", authority.id());
        state.put("validFrom", wire(authority.grantedAt()));
        state.put("expiresAt", wire(authority.expiresAt()));
        state.set("targets", tree(ceilings.stream().map(c -> c.target()).distinct().toList()));
        var refs = new ArrayList<AuditReference>();
        refs.add(new AuditReference("ROLE_ASSIGNMENT", authority.rootAssignmentId()));
        String person = null;
        for (var b : bindings) {
            refs.add(new AuditReference("PERSON_BINDING", b.bindingId()));
            refs.add(new AuditReference("MEMBERSHIP_CHANGE", b.membershipId()));
            if (b.userId() == authority.granteeUserId()) person = b.personId();
        }
        var after = state.deepCopy();
        if (!"GRANT".equals(action)) after.put("status", "REVOKED");
        dutyWithReferences(event, event, actor, "DELEGATION", action, Long.toString(authority.granteeUserId()), person, "DELEGATION_AUTHORITY", authority.id(),
                "GRANT".equals(action) ? null : state, after, at, refs);
    }

    /** The grant facts used by audit, without selection JSON, revocation text or a Person object. */
    public record ScopeAuditFacts(String id, long granteeUserId, String dutyCode, String assignmentId,
                                  String authorityId, String rootAssignmentId, LocalDateTime grantedAt,
                                  LocalDateTime expiresAt, String changeId) {}

    public void unifiedScope(ScopeAuditFacts scope,
                             UnifiedModels.Selection selection,
                             List<UnifiedModels.Binding> bindings,
                             long actor, String group, String action, LocalDateTime at) {
        var state = json.createObjectNode();
        state.put("status", "ACTIVE");
        state.put("dutyCode", scope.dutyCode());
        state.set("targets", tree(List.of(selection.target())));
        if (selection.audienceTargets() != null) state.set("audienceTargets", tree(selection.audienceTargets()));
        state.put("validFrom", wire(scope.grantedAt()));
        if (scope.expiresAt() == null) state.putNull("expiresAt");
        else state.put("expiresAt", wire(scope.expiresAt()));
        state.set("assignmentIds", tree(List.of(scope.assignmentId())));
        state.set("scopeGrantIds", tree(List.of(scope.id())));
        if (scope.authorityId() != null) state.put("delegationAuthorityId", scope.authorityId());
        var refs = new ArrayList<AuditReference>();
        refs.add(new AuditReference("ROLE_ASSIGNMENT", scope.assignmentId()));
        refs.add(new AuditReference("DUTY_CHANGE", scope.changeId()));
        if (scope.authorityId() != null) refs.add(new AuditReference("DELEGATION_AUTHORITY", scope.authorityId()));
        if (scope.rootAssignmentId() != null) refs.add(new AuditReference("ROLE_ASSIGNMENT", scope.rootAssignmentId()));
        String person = null;
        for (var b : bindings) {
            refs.add(new AuditReference("PERSON_BINDING", b.bindingId()));
            refs.add(new AuditReference("MEMBERSHIP_CHANGE", b.membershipId()));
            if (b.userId() == scope.granteeUserId()) {
                person = b.personId();
                state.put("bindingId", b.bindingId());
                state.put("membershipId", b.membershipId());
            }
        }
        ObjectNode changed = state.deepCopy();
        if (!"GRANT".equals(action)) changed.put("status", "REVOKE".equals(action) ? "REVOKED" : "SOURCE_INVALIDATED");
        for (String source : List.of("DUTY", "SCOPE")) {
            JsonNode before = null;
            if (!"GRANT".equals(action)) {
                var prior = mapper.latestDuty(source, scope.id());
                before = prior == null ? state : facts.decode(prior.getPayload()).path("after");
                if ("INVALIDATE".equals(action) && !"ACTIVE".equals(before.path("status").asText())) continue;
            }
            dutyWithReferences(group + ":" + source + ":" + scope.id(), group, actor, source, action,
                    Long.toString(scope.granteeUserId()), person, "SCOPE_GRANT", scope.id(), before, changed, at, refs);
        }
    }

    public void expireRecordedFacts(LocalDateTime now) {
        records.expireRecordedFacts(now);
    }

    public JsonNode tree(Object value) {
        return facts.tree(value);
    }
}
