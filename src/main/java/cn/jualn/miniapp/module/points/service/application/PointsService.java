package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.points.model.application.ApplicationAction;
import cn.jualn.miniapp.module.points.model.application.ApplicationStatus;
import cn.jualn.miniapp.module.points.model.application.PointApplicationDetail;
import cn.jualn.miniapp.module.points.model.application.PointsApplicationQuery;
import cn.jualn.miniapp.module.points.model.ledger.LedgerCorrection;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntry;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntryKind;
import cn.jualn.miniapp.module.points.model.receipt.PointsRequestScope;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.points.model.PointsProblems.Dependency;
import cn.jualn.miniapp.module.points.entity.PointApplication;
import cn.jualn.miniapp.module.points.entity.PointLedger;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;
import cn.jualn.miniapp.module.points.service.material.PointsPrivateMaterials;
import cn.jualn.miniapp.module.points.service.notification.PointsResultNotifications;
import cn.jualn.miniapp.common.observability.ObservabilityContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HexFormat;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.points.model.PointsProblems.conflict;
import static cn.jualn.miniapp.module.points.model.PointsProblems.forbidden;
import static cn.jualn.miniapp.module.points.model.PointsProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsProblems.invalidParameter;
import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;
import static cn.jualn.miniapp.module.points.model.PointsProblems.unavailable;

import static cn.jualn.miniapp.module.points.service.application.PointApplicationTransactions.outsideTransaction;

/**
 * Owns the transaction, lock order and immutable accounting facts. No remote side effects.
 */
@Service
public class PointsService {
    @Autowired
    private AdminAuditJournal managementAudit;
    private final PointsMapper db;
    private final PointApplicationAccess access;
    private final PointsPrivateMaterials materials;
    private final PointsResultNotifications notifications;
    private final ObjectMapper json;
    private final Clock clock;
    private final PointApplicationRecords records;
    private final TransactionTemplate transaction;
    private final TransactionTemplate targetLookup;

    // Resolve immutable beneficiary metadata in a separate, unauthorizing read. The business transaction
    // has no snapshot or application lock until its person gate and ordered owner locks are held.
    private PointApplication targetApplication(long id) {
        return targetLookup.execute(status -> records.requiredApplication(id));
    }

    private PointLedger targetLedger(long id) {
        return targetLookup.execute(status -> {
            var row = db.ledger(id);
            if (row == null) throw missing();
            return row;
        });
    }

    public PointsService(PointsMapper db,
                         PointApplicationAccess access,
                         PointsPrivateMaterials materials,
                         PointsResultNotifications notifications,
                         Clock clock,
                         PlatformTransactionManager manager) {
        this.db = db;
        this.access = access;
        this.materials = materials;
        this.notifications = notifications;
        this.clock = clock;
        this.records = new PointApplicationRecords(db, access);
        this.transaction = PointApplicationTransactions.repeatableRead(manager);
        this.targetLookup = PointApplicationTransactions.targetLookup(manager);
        // Durable receipts preserve microseconds and numeric values independently of legacy HTTP formatting.
        this.json = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public PointApplicationDetail create(CreatePointApplication command, String key) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.CREATE);
        validate(command);
        validateKey(key);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.CREATE, actor);
            lockSubjects(access.subject(actor).personId());
            access.actor(ApplicationAction.CREATE);
            var scope = new PointsRequestScope(actor, "USER", "createPointApplication", 0, key);
            PointApplicationDetail replay = replay(scope, command, PointApplicationDetail.class);
            if (replay != null) {
                records.requireOwn(actor, replay);
                access.finish(ApplicationAction.CREATE, actor, actor, false);
                return replay;
            }
            var basis = access.acceptance(actor, command.acceptingOrganizationId());
            var subject = access.subject(actor);
            var row = new PointApplication();
            row.setPersonId(subject.personId());
            row.setSubmittedBindingId(subject.bindingId());
            row.setApplicantUserId(actor);
            row.setTitle(command.title());
            row.setDescription(command.description());
            row.setFileIds(write(command.fileIds()));
            row.setStatus("PENDING");
            row.setCreatedAt(now());
            row.setAcceptingOrganizationId(basis.organizationId());
            row.setMembershipId(basis.membershipId());
            db.insertApplication(row);
            materials.bind(actor, row.getId(), command.fileIds());
            var result = records.application(records.requiredApplication(row.getId()));
            access.finishApplication(ApplicationAction.CREATE, actor, result, true);
            access.recheckAcceptance(result);
            access.audit(ApplicationAction.CREATE, actor, actor, result.applicationId(), null, key);
            save(scope, command, result);
            return result;
        });
    }

    public PointApplicationDetail close(long applicationId, String reason, String key) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.CLOSE);
        text(reason, 2000, "reason");
        validateKey(key);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.CLOSE, actor);
            lockSubjects(records.ownSubject(actor).personId());
            var row = db.lockApplication(applicationId);
            if (row == null) throw missing();
            records.requireOwn(actor, records.application(row));
            var scope = new PointsRequestScope(actor, "USER", "closeMyPointApplication", applicationId, key);
            var prior = replay(scope, reason, PointApplicationDetail.class);
            if (prior != null) {
                access.finish(ApplicationAction.CLOSE, actor, actor, false);
                return prior;
            }
            if (!"PENDING".equals(row.getStatus())) throw conflict("application-finalized");
            row.setStatus("CLOSED");
            row.setClosedAt(now());
            row.setClosedByUserId(actor);
            row.setClosureReason(reason);
            if (db.closeApplication(row) != 1) throw conflict("application-finalized");
            var result = records.application(records.requiredApplication(row.getId()));
            access.finish(ApplicationAction.CLOSE, actor, actor, false);
            access.audit(ApplicationAction.CLOSE, actor, row.getApplicantUserId(), applicationId, null, key);
            save(scope, reason, result);
            return result;
        });
    }

    public PointApplicationDetail review(long applicationId, ReviewPointApplication command, String key) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.REVIEW);
        validate(command);
        validateKey(key);
        var first = targetApplication(applicationId);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.REVIEW, actor, first.getApplicantUserId());
            access.requireApplication(actor, records.application(first), ApplicationAction.REVIEW);
            rejectSelf(actor, first.getApplicantUserId(), first.getPersonId());
            lockSubjects(first.getPersonId());
            var row = db.lockApplication(applicationId);
            access.actor(ApplicationAction.REVIEW);
            access.requireApplication(actor, records.application(row), ApplicationAction.REVIEW);
            var scope = new PointsRequestScope(actor, "ADMIN", "reviewPointApplication", applicationId, key);
            managementAudit.confirmed(actor, "reviewPointApplication", "POINT_APPLICATION", Long.toString(applicationId));
            PointApplicationDetail replay = replay(scope, command, PointApplicationDetail.class);
            if (replay != null) {
                access.finishApplication(ApplicationAction.REVIEW, actor, records.application(row), false);
                return replay;
            }
            if (!"PENDING".equals(row.getStatus())) throw conflict("application-finalized");
            row.setReviewerUserId(actor);
            row.setReviewedAt(now());
            row.setReviewNote(command.reviewNote());
            if (command.decision() == ApplicationStatus.APPROVED) {
                requireEligible(row.getPersonId());
                materials.require(records.application(row));
                PointsAmounts.adding(row.getPersonId(), db.lockedTotals(row.getPersonId()), command.awardedPoints(), now());
                var grant = entry(row, actor, LedgerEntryKind.GRANT, command.awardedPoints(), command.reviewNote(), null);
                db.insertLedger(grant);
                row.setGrantLedgerId(grant.getId());
                row.setAwardedPoints(command.awardedPoints());
            }
            row.setStatus(command.decision().name());
            if (db.finishApplication(row) != 1) throw conflict("application-finalized");
            var result = records.application(records.requiredApplication(row.getId()));
            notifications.accept(result, null);
            access.finishApplication(ApplicationAction.REVIEW, actor, result, command.decision() == ApplicationStatus.APPROVED);
            access.recheckAcceptance(result);
            access.audit(ApplicationAction.REVIEW, actor, row.getApplicantUserId(), row.getId(), row.getGrantLedgerId(), key);
            save(scope, command, result);
            return result;
        });
    }

    public LedgerEntry reverse(long ledgerId, ReverseLedgerCommand command, String key) {
        return (LedgerEntry) adjust(ledgerId, command.reason(), command.basis(), null, key);
    }

    public LedgerCorrection correct(long ledgerId, CorrectLedgerCommand command, String key) {
        if (command.correctedPoints() < 1 || command.correctedPoints() > 10) throw invalid("correctedPoints");
        return (LedgerCorrection) adjust(ledgerId, command.reason(), command.basis(), command.correctedPoints(), key);
    }

    private Object adjust(long ledgerId, String reason, String basis, Integer points, String key) {
        outsideTransaction();
        var action = points == null ? ApplicationAction.REVERSE : ApplicationAction.CORRECT;
        long actor = access.actor(action);
        text(reason, 2000, "reason");
        text(basis, 2000, "basis");
        validateKey(key);
        var original = targetLedger(ledgerId);
        var first = targetApplication(original.getApplicationId());
        var command = points == null ? (Object) new ReverseLedgerCommand(reason, basis) : new CorrectLedgerCommand(points, reason, basis);
        return transaction.execute(status -> {
            access.begin(action, actor);
            access.requireApplication(actor, records.application(first), action);
            rejectSelf(actor, original.getApplicantUserId(), original.getPersonId());
            lockSubjects(original.getPersonId());
            var app = db.lockApplication(original.getApplicationId());
            access.actor(action);
            access.requireApplication(actor, records.application(app), action);
            rejectSelf(actor, original.getApplicantUserId(), original.getPersonId());
            var scope = new PointsRequestScope(actor, "ADMIN", points == null ? "reversePointGrant" : "correctPointGrant", ledgerId, key);
            managementAudit.confirmed(actor, scope.operation(), "POINT_LEDGER", Long.toString(ledgerId));
            Object prior = points == null ? replay(scope, command, LedgerEntry.class) : replay(scope, command, LedgerCorrection.class);
            if (prior != null) {
                access.finishApplication(action, actor, records.application(app), false);
                return prior;
            }
            if (!java.util.Set.of("GRANT", "CORRECTION_GRANT").contains(original.getKind()))
                throw conflict("reversal-target-invalid");
            if (db.reversal(ledgerId) != null) throw conflict("grant-already-reversed");
            if (!"APPROVED".equals(app.getStatus())
                    || !original.getPersonId().equals(app.getPersonId()) || !original.getSubmittedBindingId().equals(app.getSubmittedBindingId())
                    || !original.getApplicantUserId().equals(app.getApplicantUserId())
                    || !original.getAcceptingOrganizationId().equals(app.getAcceptingOrganizationId()) || !original.getMembershipId().equals(app.getMembershipId()))
                throw unavailable(Dependency.AUTHORIZATION);
            if (points != null && points == original.getPointsDelta()) throw conflict("correction-unchanged");
            PointsAmounts.adding(original.getPersonId(), db.lockedTotals(original.getPersonId()), -original.getPointsDelta(), now());
            String correctionId = points == null ? null : java.util.UUID.randomUUID().toString();
            var reversal = entry(app, actor, LedgerEntryKind.REVERSAL, -original.getPointsDelta(), reason, ledgerId);
            reversal.setBasis(basis);
            reversal.setCorrectionId(correctionId);
            db.insertLedger(reversal);
            Object result;
            if (points == null) {
                result = records.ledger(reversal);
                notifications.accept(records.application(records.requiredApplication(app.getId())), (LedgerEntry) result);
            } else {
                PointsAmounts.adding(original.getPersonId(), db.lockedTotals(original.getPersonId()), points, now());
                var replacement = entry(app, actor, LedgerEntryKind.CORRECTION_GRANT, points, reason, ledgerId);
                replacement.setCreatedAt(reversal.getCreatedAt());
                replacement.setBasis(basis);
                replacement.setCorrectionId(correctionId);
                db.insertLedger(replacement);
                var correction = new LedgerCorrection(correctionId, app.getId(), app.getPersonId(), ledgerId, actor, reason, basis, reversal.getCreatedAt(), records.ledger(reversal), records.ledger(replacement));
                notifications.acceptCorrection(records.application(records.requiredApplication(app.getId())), correction);
                result = correction;
            }
            access.finishApplication(action, actor, records.application(app), false);
            access.audit(action, actor, original.getApplicantUserId(), app.getId(), reversal.getId(), key);
            save(scope, command, result);
            return result;
        });
    }

    private void requireEligible(String person) {
        if (!access.approvalEligiblePerson(person)) throw forbidden("ineligible");
    }

    private void rejectSelf(long actor, long submittedUser, String person) {
        if (actor == submittedUser || access.self(actor, person)) throw forbidden("self-review-forbidden");
    }

    private void lockSubjects(String... people) {
        Arrays.stream(people).distinct().sorted().forEach(person -> {
            db.ensureSubject(person);
            db.lockSubject(person);
        });
    }

    private PointLedger entry(PointApplication app, long actor, LedgerEntryKind kind, int delta, String reason, Long original) {
        var row = new PointLedger();
        row.setPersonId(app.getPersonId());
        row.setSubmittedBindingId(app.getSubmittedBindingId());
        row.setApplicantUserId(app.getApplicantUserId());
        row.setApplicationId(app.getId());
        row.setKind(kind.name());
        row.setPointsDelta(delta);
        row.setOperatorUserId(actor);
        row.setReason(reason);
        row.setOriginalLedgerId(original);
        row.setCreatedAt(now());
        row.setAcceptingOrganizationId(app.getAcceptingOrganizationId());
        row.setMembershipId(app.getMembershipId());
        row.setTraceId(org.slf4j.MDC.get(ObservabilityContext.TRACE_ID));
        return row;
    }

    private <T> T replay(PointsRequestScope scope, Object payload, Class<T> type) {
        var receipt = db.receipt(scope);
        if (receipt == null) return null;
        if (!receipt.fingerprint().equals(hash(payload))) throw conflict("idempotency-conflict");
        try {
            return json.readValue(receipt.resultJson(), type);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Invalid persisted Points receipt", failure);
        }
    }

    private void save(PointsRequestScope scope, Object payload, Object result) {
        db.saveReceipt(scope, hash(payload), write(result), now());
        if ("ADMIN".equals(scope.session()))
            managementAudit.operation(java.util.UUID.randomUUID().toString(), scope.actor(), scope.operation(), "reviewPointApplication".equals(scope.operation()) ? "POINT_APPLICATION" : "POINT_LEDGER", String.valueOf(scope.target()), now());
    }

    private String hash(Object payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(write(payload).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Cannot encode Points fact", failure);
        }
    }

    private LocalDateTime now() {
        return PlatformTime.utcNow(clock).truncatedTo(ChronoUnit.MICROS);
    }

    public static void validateKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,128}")) throw invalidParameter("header", "Idempotency-Key");
    }

    public static void text(String value, int max, String field) {
        if (value == null || value.codePoints().noneMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c))
                || value.codePointCount(0, value.length()) > max) throw invalid(field);
    }

    public static void validate(CreatePointApplication command) {
        if (command.acceptingOrganizationId() == null || command.acceptingOrganizationId().isBlank() || command.acceptingOrganizationId().length() > 128)
            throw invalid("acceptingOrganizationId");
        text(command.title(), 120, "title");
        text(command.description(), 10000, "description");
        if (command.fileIds().isEmpty() || command.fileIds().size() > 9 || command.fileIds().stream().distinct().count() != command.fileIds().size())
            throw invalid("fileIds");
        command.fileIds().forEach(id -> {
            if (id == null || id.isEmpty() || id.length() > 128) throw invalid("fileIds");
        });
    }

    public static void validate(ReviewPointApplication command) {
        if (command.reviewNote() != null) text(command.reviewNote(), 2000, "reviewNote");
        if (command.decision() == null || !java.util.Set.of(ApplicationStatus.APPROVED, ApplicationStatus.REJECTED).contains(command.decision()))
            throw invalid("decision");
        if (command.decision() == ApplicationStatus.APPROVED ? command.awardedPoints() == null || (command.awardedPoints() < 1 || command.awardedPoints() > 10) : command.awardedPoints() != null)
            throw invalid("awardedPoints");
    }

    public static void validate(PointsApplicationQuery q) {
        if (q.page() < 1 || q.pageSize() < 1 || q.pageSize() > 100) throw invalid("page");
        if (q.search() != null && q.search().codePointCount(0,q.search().length()) > 100) throw invalid("q");
    }

}
