package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.model.LocalMembership;
import cn.jualn.miniapp.module.person.model.LocalMembership.LocalMemberChange;
import cn.jualn.miniapp.module.person.model.PersonFactHistory;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.roster.RosterCompleteness;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.model.PersonOrganization;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.time.LocalDateTime;


import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import static cn.jualn.miniapp.module.person.PersonProblems.conflict;
import static cn.jualn.miniapp.module.person.PersonProblems.problem;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Shared immutable Person fact events, receipts and their historical representation. */
@Service
@RequiredArgsConstructor
public class PersonFactJournal {
    private final PersonMapper mapper;
    private final cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal managementAudit;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    record LocalAudit(String kind, LocalMembership fact) {
    }

    <T> PersonFactHistory<T> history(PersonRows.Event e, Class<T> type) {
        return new PersonFactHistory<>(e.getId(), e.getAggregateId(), e.getOperation(), decode(e.getBeforeJson(), type), decode(e.getAfterJson(), type), Long.toString(e.getOperatorUserId()), e.getRecordedAt(), e.getReason(), e.getVerificationReference(), e.getSource());
    }

    <T> Resource<T> receipt(long actor, String operation, String target, String key, Object command, Class<T> type) {
        var r = mapper.receipt(actor, operation, target, key);
        if (r == null) return null;
        if (!fingerprint(command).equals(r.getFingerprint()))
            throw problem(HttpStatus.CONFLICT, "person-idempotency-conflict");
        var event = mapper.event(r.getEventId());
        if (event == null || !r.getId().equals(event.getReceiptId())) throw unavailable();
        return new Resource<>(decode(r.getResultJson(), type), r.getEtag(), r.getLocation(), r.getStatus());
    }

    void persist(long actor, String op, String target, String key, Object command, String eventId, String aggregate, long version, String operation, Object before, Object after, String reason, String reference, String source, String corrects, Resource<?> result, LocalDateTime now) {
        persist(actor, op, target, key, command, eventId, aggregate, version, operation, before, after, reason, reference, source, corrects, result, now, null);
    }

    void persist(long actor, String op, String target, String key, Object command, String eventId, String aggregate, long version, String operation, Object before, Object after, String reason, String reference, String source, String corrects, Resource<?> result, LocalDateTime now, LocalMembership localBefore) {
        String receipt = id();
        var e = new PersonRows.Event();
        e.setId(eventId);
        e.setAggregateType(aggregate);
        e.setAggregateId("PERSON".equals(aggregate) ? target : aggregateId(after));
        e.setAggregateVersion(version);
        e.setOperation(operation);
        e.setBeforeJson(before == null ? null : encode(before));
        e.setAfterJson(encode(after));
        e.setOperatorUserId(actor);
        e.setRecordedAt(now);
        e.setReason(reason);
        e.setVerificationReference(reference);
        e.setSource(source);
        e.setCorrectsEventId(corrects);
        e.setReceiptId(receipt);
        e.setTraceId(org.slf4j.MDC.get("traceId"));
        if (result.value() instanceof LocalMembership local) {
            e.setAggregateId(local.personId());
            e.setLocalOrganizationId(local.organizationId());
            e.setLocalBeforeJson(encode(localBefore));
            e.setLocalAfterJson(encode(new LocalAudit(((LocalMemberChange) command).kind().name(), local)));
        }
        if ("PERSON".equals(aggregate)) e.setPersonId(e.getAggregateId());
        one(mapper.insertEvent(e));
        var r = new PersonRows.Receipt();
        r.setId(receipt);
        r.setActor(actor);
        r.setOperation(op);
        r.setTarget(target);
        r.setCommandKey(key);
        r.setFingerprint(fingerprint(command));
        r.setResultJson(encode(result.value()));
        r.setEtag(result.etag());
        r.setLocation(result.location());
        r.setStatus(result.status());
        r.setEventId(eventId);
        r.setCreatedAt(now);
        one(mapper.insertReceipt(r));
        managementAudit.personFact(eventId, receipt, actor, op, aggregate, e.getAggregateId(), e.getPersonId(), e.getBeforeJson(), e.getAfterJson(), now);
    }

    private String aggregateId(Object after) {
        if (after instanceof RosterCompleteness r) return r.organizationId();
        if (after instanceof PersonOrganization o) return o.organizationId();
        if (after instanceof PersonScopeGrant s) return s.scopeGrantId();
        throw unavailable();
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw unavailable();
        }
    }

    <T> T decode(String value, Class<T> type) {
        if (value == null) return null;
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException failure) {
            throw unavailable();
        }
    }

    private String fingerprint(Object value) {
        return hash(encode(value));
    }

    <T> Resource<T> result(T value, int status, String location) {
        return new Resource<>(value, "\"" + fingerprint(value) + "\"", location, status);
    }

    void etag(String supplied, Object value) {
        if (supplied == null) throw problem(HttpStatus.PRECONDITION_REQUIRED, "precondition-required");
        if (!supplied.matches("\"[^\"\\r\\n]+\""))
            throw ContractProblemException.validation(new ContractProblemException.Violation("header", "If-Match", "INVALID_VALUE", "Use a single strong ETag"));
        if (!result(value, 200, null).etag().equals(supplied))
            throw problem(HttpStatus.PRECONDITION_FAILED, "precondition-failed");
    }

    public static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,128}"))
            throw ContractProblemException.validation(new ContractProblemException.Violation("header", "Idempotency-Key", "INVALID_VALUE", "Invalid idempotency key"));
    }

    public static void one(int count) {
        if (count != 1) throw unavailable();
    }

}
