package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.notification.ServiceProposalNotifications;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Proposal;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Recognition;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.SERVICE_PROPOSAL_REVIEW;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.*;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.recognizedMinutes;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.CATEGORIES;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ServiceHoursProposals {
    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED", "CLOSED");
    private final ServiceHoursMapper store;
    private final ServiceHoursService core;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final PersonCatalog stages;
    private final PointsAcceptancePolicy acceptance;
    private final PointMaterialService materials;
    private final ServiceProposalNotifications notifications;
    private final ObjectMapper json;
    @org.springframework.beans.factory.annotation.Autowired
    private cn.jualn.miniapp.module.points.mapper.CompetitionMapper competition;

    public String materialBinding(long user, boolean requireNewProposalEligibility) {
        String person = authorization.self(user);
        var binding = people.currentAccountBinding(user);
        if (binding == null) throw denied();
        if (requireNewProposalEligibility) {
            var now = people.now();
            eligibleStage(person, now);
            if (people.positiveOrganizations(person, now).stream().noneMatch(acceptance::qualified)) throw denied();
        }
        return binding.bindingId();
    }

    public JsonNode create(long user, String key, JsonNode body) {
        fields(body, "organizationId", "category", "kind", "target", "claimedMinutes", "description", "fileIds");
        String person = authorization.self(user);
        var binding = people.currentAccountBinding(user);
        if (binding == null) throw denied();
        String organization = id(body, "organizationId");
        var now = people.now();
        eligibleStage(person, now);
        String membership = people.cycle(person, organization, now);
        if (membership == null || !acceptance.qualified(organization)) throw denied();
        String kind = choice(body, "kind", Set.of("MISSING_RECORD", "ATTENDANCE_EXCEPTION", "DURATION_CORRECTION"));
        String category = choice(body, "category", CATEGORIES);
        recognizedMinutes(body, "claimedMinutes", category);
        text(body, "description", 2000);
        var files = fileIds(body);
        var fingerprint = json.createObjectNode().put("bindingId", binding.bindingId());
        fingerprint.set("submission", body);
        return core.command(user, "USER", "create-proposal", "", key, fingerprint, () -> {
            var target = body.path("target");
            validateTarget(person, organization, category, kind, target, now);
            var row = new Proposal(id(), person, organization, user, binding.bindingId(), membership, "PENDING",
                    now, body.toString(), null, core.personLabel(person).displayName());
            String targetKey = switch (target.path("kind").asText()) {
                case "SESSION" -> "session:" + target.path("sessionId").asText();
                case "RECORD" -> "record:" + target.path("recordId").asText();
                default -> json.valueToTree(List.of(organization, category, target.path("date").asText(),
                        target.path("title").asText().strip().toLowerCase(java.util.Locale.ROOT))).toString();
            };
            try {
                store.insertProposal(row, hash(targetKey));
            } catch (org.springframework.dao.DuplicateKeyException failure) {
                throw duplicate();
            }
            materials.bindProposal(user, binding.bindingId(), row.id(), files);
            return view(row);
        });
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record ProposalDetail(String proposalId, String personId, String personDisplayName, String submittedUserId,
                                 String submittedBindingId, String membershipId, String status, String submittedAt,
                                 ProposalSubmission submission, ProposalResolution resolution) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record ProposalSubmission(String organizationId, String kind, String category, ProposalTarget target,
                                     String description, Integer claimedMinutes, List<String> fileIds) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record ProposalResolution(String actorUserId, String decidedAt, String reason, String recordId,
                                     String recordVersion, Integer recognizedMinutes) {}

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record ProposalTarget(String kind, String sessionId, String recordId, String expectedVersion, String title, String date) {}

    public PageResult<ProposalDetail> list(long actor, boolean admin, String organization, String status, int limit, String cursor) {
        if (status != null && !STATUSES.contains(status)) throw invalid("status");
        var scope = admin ? authorization.read(actor, SERVICE_PROPOSAL_REVIEW).filter(organization) : null;
        String person = admin ? null : authorization.self(actor);
        var page = page("service-proposals-" + admin, actor, limit, cursor, organization, status, person);
        return page.fromWindow(store.proposals(scope, person, status, page.offset(), page.fetch()).stream()
                .map(row -> detail(row)).toList());
    }

    public ProposalDetail get(long actor, boolean admin, String proposal) {
        return detail(authorized(actor, admin, proposal));
    }

    public JsonNode close(long actor, String proposal, String key, JsonNode body) {
        fields(body, "reason");
        String person = authorization.self(actor);
        var row = proposal(proposal, true);
        if (!person.equals(row.person())) throw missing();
        return core.command(actor, "USER", "close-proposal", proposal, key, body, () -> finish(actor, row,
                "CLOSED", text(body, "reason", 2000), store.now(), null));
    }

    public JsonNode review(long actor, String proposal, String key, JsonNode body) {
        var decision = authorization.begin(actor);
        var row = proposal(proposal, true);
        authorization.requireWrite(decision, row.organization(), SERVICE_PROPOSAL_REVIEW);
        if (actor == row.user()) throw cn.jualn.miniapp.module.points.model.PointsProblems.forbidden("self-review-forbidden");
        authorization.independentActor(actor, row.person());
        String outcome = choice(body, "decision", Set.of("APPROVE", "REJECT"));
        return core.command(actor, "ADMIN", "review-proposal", proposal, key, body, () -> {
            requirePending(row);
            LocalDateTime now = people.now();
            if (!people.sameCycle(row.person(), row.organization(), row.membership(), now)
                    || !acceptance.qualified(row.organization())) throw state("提议原受理资格已经变化");
            Recognition record = null;
            if ("APPROVE".equals(outcome)) {
                fields(body, "decision", "minutes", "reason", "sessionId");
                eligibleStage(row.person(), now);
                var binding = people.deliveryBinding(row.person());
                if (binding == null || binding.bindingId() == null || binding.userId() == null) throw denied();
                for (var file : fileIds(parse(row.submission()))) {
                    materials.requireProposalMaterial(file, row.id(), row.user());
                }
                record = approve(actor, row, body, now);
            } else {
                fields(body, "decision", "reason");
            }
            var status = record == null ? "REJECTED" : "APPROVED";
            var response = finish(actor, row, status, text(body, "reason", 2000), now, record);
            notifications.enqueue(row.id(), row.person(), status, now);
            return response;
        });
    }

    private Recognition approve(long actor, Proposal row, JsonNode body, LocalDateTime now) {
        var submission = parse(row.submission());
        var target = submission.path("target");
        Integer minutes = recognizedMinutes(body, "minutes", submission.path("category").asText());
        String reason = text(body, "reason", 2000);
        String kind = target.path("kind").asText();
        if (!"OFFLINE".equals(kind) && body.has("sessionId")) throw invalid("sessionId");
        if ("RECORD".equals(kind)) {
            var record = core.record(id(target, "recordId"));
            core.locked(record.sessionId());
            record = core.record(record.id());
            verifyRecord(record, row.person(), row.organization(), submission.path("category").asText(), target);
            return core.change(actor, record, "CORRECT", minutes, reason, now, row.id());
        }
        String category = submission.path("category").asText();
        Context context;
        if ("OFFLINE".equals(kind) && !body.has("sessionId")) {
            var date = date(text(target, "date", 10), "date");
            context = core.offline(actor, row.person(), row.organization(), category, text(target, "title", 200),
                    date, date, null, now);
        } else {
            context = core.locked("OFFLINE".equals(kind) ? id(body, "sessionId") : id(target, "sessionId"));
        }
        verifyContext(context, row.organization(), category);
        core.ready(context, now);
        var participant = store.participant(context.session().id(), row.person());
        if ("OFFLINE".equals(kind)) {
            var date = date(text(target, "date", 10), "date");
            if (context.session().ordinal() != null || !date.equals(context.session().from())) throw state("场次日期与线下提议不一致");
            if (participant == null) participant = core.manualParticipant(actor, context, row.person(), "PROPOSAL");
        }
        if (participant == null || "REMOVED".equals(participant.state())) throw missing();
        if (participant.recordId() != null) throw duplicate();
        if ("ATTENDANCE_EXCEPTION".equals(submission.path("kind").asText())
                && attendanceIssue(context.session(), participant, now) == null) throw state("场次无待核实异常");
        return core.recognize(actor, participant, "PROPOSAL", minutes, reason, now, row.id(), null);
    }

    private void validateTarget(String person, String organization, String category, String kind, JsonNode target,
                                LocalDateTime now) {
        String type = choice(target, "kind", Set.of("OFFLINE", "SESSION", "RECORD"));
        switch (kind) {
            case "DURATION_CORRECTION" -> {
                if (!"RECORD".equals(type)) throw invalid("target");
                fields(target, "kind", "recordId", "expectedVersion");
                verifyRecord(core.record(id(target, "recordId")), person, organization, category, target);
            }
            case "MISSING_RECORD", "ATTENDANCE_EXCEPTION" -> {
                if ("OFFLINE".equals(type) && "MISSING_RECORD".equals(kind)) {
                    fields(target, "kind", "title", "date");
                    String title = text(target, "title", 200);
                    var date = date(text(target, "date", 10), "date");
                    if (date.isAfter(shanghaiDate(now))) throw state("线下服务尚未发生");
                    if (store.hasRelatedFact(organization, category, title, date, date, null, person, "")) throw duplicate();
                } else {
                    if (!"SESSION".equals(type)) throw invalid("target");
                    fields(target, "kind", "sessionId");
                    var context = core.context(id(target, "sessionId"));
                    verifyContext(context, organization, category);
                    var participant = core.participant(context.session().id(), person);
                    if ("REMOVED".equals(participant.state())) throw missing();
                    if (participant.recordId() != null) throw duplicate();
                    if ("ATTENDANCE_EXCEPTION".equals(kind)
                            && attendanceIssue(context.session(), participant, now) == null) throw state("场次无待核实异常");
                }
            }
            default -> throw invalid("kind");
        }
    }

    private static void verifyRecord(Recognition row, String person, String organization, String category, JsonNode target) {
        if (!row.personId().equals(person) || !row.organization().equals(organization)
                || !row.category().equals(category)) throw missing();
        version(target, row.version());
        if (!"EFFECTIVE".equals(row.state())) throw state("服务记录已经撤销");
    }

    private static void verifyContext(Context context, String organization, String category) {
        if (!context.item().organization().equals(organization) || !context.item().category().equals(category)) throw missing();
    }

    public record ProposalFile(PointMaterial.File file, String proposalId, String competitionClaimId) {}

    public ProposalFile file(long actor, String file) {
        String person = authorization.self(actor);
        var material = materials.proposalMaterial(file);
        authorizeMaterial(actor, person, material);
        return new ProposalFile(material.file(), material.proposalId(), material.competitionClaimId());
    }

    public PointMaterial.Access fileAccess(long actor, String file) {
        String person = authorization.self(actor);
        var material = materials.proposalMaterial(file);
        authorizeMaterial(actor, person, material);
        if (material.appealId() != null)
            return materials.appealAccess(actor, file, material.appealId(), material.file().ownerUserId(), false);
        if (material.competitionClaimId() != null)
            return materials.competitionAccess(actor, file, material.competitionClaimId(), material.file().ownerUserId(), false);
        return material.proposalId() == null ? materials.proposalDraftAccess(actor, file, material.bindingId())
                : materials.proposalAccess(actor, file, material.proposalId(), material.file().ownerUserId());
    }

    public PointMaterial.Access reviewFile(long actor, String proposal, String file) {
        var scope = authorization.scope(authorization.begin(actor), SERVICE_PROPOSAL_REVIEW);
        var row = proposal(proposal, false);
        scope.require(row.organization());
        if (!fileIds(parse(row.submission())).contains(file)) throw missing();
        return materials.proposalAccess(actor, file, proposal, row.user());
    }

    private void authorizeMaterial(long actor, String person, PointMaterialService.ProposalMaterial material) {
        if (material.proposalId() != null) {
            var row = proposal(material.proposalId(), false);
            if (!person.equals(row.person()) || !fileIds(parse(row.submission())).contains(material.file().fileId())) throw missing();
        } else if (material.appealId() != null) {
            if (!person.equals(store.appealOwner(material.appealId()))) throw missing();
        } else if (material.competitionClaimId() != null) {
            var row = competition.claim(material.competitionClaimId(), false);
            if (row == null || !person.equals(row.person())
                    || !fileIds(parse(row.representation()).path("submission")).contains(material.file().fileId())) throw missing();
        } else {
            var current = people.currentAccountBinding(actor);
            if (current == null || actor != material.file().ownerUserId()
                    || !material.bindingId().equals(current.bindingId())) throw missing();
        }
    }

    public void eligibleStage(String person, LocalDateTime now) {
        people.requirePerson(person);
        if (!stages.pointsPolicyReady()) throw cn.jualn.miniapp.module.points.model.PointsProblems.unavailable(
                cn.jualn.miniapp.module.points.model.PointsProblems.Dependency.BUSINESS_ELIGIBILITY);
        String stage = people.developmentStage(person, now);
        if (stage == null || !stages.pointsEligibleStage(stage)) throw denied();
    }

    private Map<String,Object> finish(long actor, Proposal row, String status, String reason, LocalDateTime now,
                                      Recognition record) {
        requirePending(row);
        var resolution = wire("actorUserId", Long.toString(actor), "decidedAt", wireTime(now), "reason", reason,
                "recordId", record == null ? null : record.id(), "recordVersion",
                record == null ? null : Long.toString(record.version()), "recognizedMinutes",
                record == null ? null : record.minutes());
        if (store.finishProposal(row.id(), status, json.valueToTree(resolution).toString()) != 1)
            throw state("提议已结束");
        return view(proposal(row.id(), false));
    }

    private static void requirePending(Proposal row) {
        if (!"PENDING".equals(row.status())) throw state("提议已结束");
    }

    private Proposal authorized(long actor, boolean admin, String proposal) {
        var row = proposal(proposal, false);
        if (admin) authorization.read(actor, SERVICE_PROPOSAL_REVIEW).require(row.organization());
        else if (!authorization.self(actor).equals(row.person())) throw missing();
        return row;
    }

    private Proposal proposal(String id, boolean lock) {
        var row = store.proposal(id, lock);
        if (row == null) throw missing();
        return row;
    }

    private ProposalDetail detail(Proposal row) {
        return new ProposalDetail(row.id(), row.person(), row.name(), Long.toString(row.user()), row.binding(), row.membership(),
                row.status(), wireTime(row.submittedAt()), json.convertValue(parse(row.submission()), ProposalSubmission.class),
                row.resolution() == null ? null : json.convertValue(parse(row.resolution()), ProposalResolution.class));
    }

    private Map<String,Object> view(Proposal row) {
        return wire("proposalId", row.id(), "personId", row.person(), "personDisplayName", row.name(),
                "submittedUserId", Long.toString(row.user()), "submittedBindingId", row.binding(), "membershipId",
                row.membership(), "status", row.status(), "submittedAt", wireTime(row.submittedAt()), "submission",
                parse(row.submission()), "resolution", row.resolution() == null ? null : parse(row.resolution()));
    }

    private static List<String> fileIds(JsonNode body) {
        if (!body.has("fileIds")) return List.of();
        var files = body.path("fileIds");
        if (!files.isArray() || files.size() > 9) throw invalid("fileIds");
        return files.isEmpty() ? List.of() : ids(body, "fileIds");
    }

    private JsonNode parse(String value) {
        try {
            return json.readTree(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unreadable service proposal", failure);
        }
    }
}
