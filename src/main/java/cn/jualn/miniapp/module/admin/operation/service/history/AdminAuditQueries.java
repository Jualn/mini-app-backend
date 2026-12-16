package cn.jualn.miniapp.module.admin.operation.service.history;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.admin.operation.mapper.AdminAuditMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.cursor.RbacCursorCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AdminAuditQueries {
    private final AdminAuditMapper mapper;
    private final CurrentAuthorization authorization;
    private final RbacCursorCodec cursors;
    private final ObjectMapper json;
    private final ObjectMapper cursorJson = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    public void root(long actor) {
        RbacModels.Decision decision;
        try {
            decision = authorization.current(actor);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) throw unavailable();
            throw failure;
        } catch (DataAccessException failure) {
            throw unavailable();
        }
        if (decision.grants().stream().noneMatch(g -> decision.owns(g.assignmentId())))
            throw ContractProblemException.forbidden("Current ROOT required");
    }

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    public AdminAuditPage page(AdminAuditQuery q, String cursor) {
        root(q.actor());
        validate(q, cursor);
        String binding = hash(q);
        var position = position(cursor, binding, q.actor());
        var fetch = new AdminAuditQuery(q.kind(), q.actor(), q.after(), q.before(), q.person(), q.user(), q.source(),
                q.actorUser(), q.operation(), q.targetType(), q.targetId(), q.result(), q.size() + 1);
        var rows = mapper.page(fetch, position.high(), position.time(), position.id());
        boolean more = rows.size() > q.size();
        rows = rows.stream().limit(q.size()).toList();
        String next = null;
        if (more) {
            var end = rows.get(rows.size() - 1);
            next = cursors.encode(new RbacCursorCodec.Anchor(1, "ADMIN_AUDIT", q.actor(), binding, q.before().toString(),
                    null, null, position.high(), end.getRecordedAt().toString(), end.getId()));
        }
        List<JsonNode> items = new ArrayList<>();
        try {
            for (var row : rows) items.add(json.readTree(row.getPayload()));
        } catch (IOException failure) {
            throw unavailable();
        }
        var coverage = AuditCoverage.forKind(q.kind(), mapper.coverage(q.kind()));
        root(q.actor());
        return new AdminAuditPage(items, next, coverage);
    }

    private void validate(AdminAuditQuery q, String cursor) {
        if (q.size() < 1 || q.size() > 100 || q.after() == null || q.before() == null || !q.before().isAfter(q.after())
                || Duration.between(q.after(), q.before()).compareTo(Duration.ofDays(31)) > 0) throw invalid();
        if ("DUTY".equals(q.kind()) && ((q.person() == null) == (q.user() == null)
                || q.source() != null && !AuditCoverage.isDutySource(q.source()))) throw invalid();
        if (q.result() != null && !Set.of("SUCCEEDED", "REJECTED", "FAILED", "UNKNOWN").contains(q.result()))
            throw invalid();
        for (String id : Arrays.asList(q.person(), q.user(), q.actorUser(), q.targetId()))
            if (id != null && (id.isBlank() || id.length() > 128)) throw invalid();
        if (q.operation() != null && (q.operation().isBlank() || q.operation().length() > 128)
                || q.targetType() != null && (q.targetType().isBlank() || q.targetType().length() > 64)) throw invalid();
        if (cursor != null && (cursor.isBlank() || cursor.length() > 1024)) throw invalidCursor();
    }

    private record Position(long high, LocalDateTime time, String id) {}

    private Position position(String cursor, String binding, long actor) {
        if (cursor == null) return new Position(mapper.highWater(), null, null);
        try {
            var anchor = cursors.decode(cursor);
            if (!"ADMIN_AUDIT".equals(anchor.kind()) || anchor.actor() != actor || !binding.equals(anchor.binding()))
                throw invalidCursor();
            return new Position(anchor.highOrder(), LocalDateTime.parse(anchor.lastTime()), anchor.lastId());
        } catch (RuntimeException failure) {
            throw invalidCursor();
        }
    }

    private String hash(AdminAuditQuery q) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cursorJson.writeValueAsBytes(q)));
        } catch (IOException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    public static ContractProblemException unavailable() {
        return new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/admin-audit-unavailable", "Audit source unavailable");
    }

    public static ContractProblemException invalid() {
        return ContractProblemException.validation(
                new ContractProblemException.Violation("query", "/", "INVALID_VALUE", "Invalid audit query"));
    }

    private ContractProblemException invalidCursor() {
        return new ContractProblemException(HttpStatus.BAD_REQUEST, "/problems/invalid-cursor", "Restart the audit query");
    }
}
