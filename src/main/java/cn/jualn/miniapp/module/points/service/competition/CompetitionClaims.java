package cn.jualn.miniapp.module.points.service.competition;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.hours.ServiceHoursProposals;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.notification.ServiceProposalNotifications;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;

import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.CompetitionMapper;
import cn.jualn.miniapp.module.points.mapper.CompetitionMapper.Claim;
import cn.jualn.miniapp.module.points.mapper.CompetitionMapper.Record;
import cn.jualn.miniapp.module.points.mapper.PointsPlanMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.POINTS_COMPETITION_REVIEW;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.denied;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.numericId;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;
import static cn.jualn.miniapp.module.points.model.PointsPage.page;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class CompetitionClaims {
    private static final List<String> AWARDS = List.of("PARTICIPATION", "COLLEGE", "SCHOOL", "PROVINCIAL", "NATIONAL_OR_ABOVE");

    private final CompetitionMapper store;
    private final PointsPlanMapper plans;
    private final PointsPlanService planService;
    private final ServiceHoursMapper clock;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ServiceHoursProposals proposals;
    private final PointsAcceptancePolicy acceptance;
    private final PointMaterialService materials;
    private final ServiceProposalNotifications notices;
    private final ObjectMapper json;

    public record RevisionReference(String planId, String revisionId) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record IntakeOption(String project, String organizationId, RevisionReference plan, String title, String intake,
                               String evidenceRequirements, List<String> acceptedEventTypes) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EditionDetail(String editionId, String organizationId, String name, String organizer,
                                String edition, String discipline, String eventType) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ClaimSubmission(String organizationId, RevisionReference plan, String registeredEditionId,
                                  String eventName, String organizer, String edition, String discipline,
                                  String occurredOn, String awardedOn, String claimedAward, String description,
                                  List<String> fileIds, String eventType) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ClaimDetail(String claimId, String version, String personId, String submittedUserId, String submittedBindingId,
                              String membershipId, String submittedAt, ClaimSubmission submission, String status, String recordId,
                              String decidedByUserId, String decidedAt, String decisionReason) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CompetitionRecordDetail(String recordId, EditionDetail edition, String personId, String organizationId,
                                          String occurredOn, String awardedOn, String award, String status, String version) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RecordEvent(String version, String actorUserId, String recordedAt, String action,
                              String award, String awardedOn, String claimId, String reason) {}
    public record CompetitionHistory(CompetitionRecordDetail record, List<RecordEvent> history) {}

    public PageResult<IntakeOption> intake(long user, String organization, int limit, String cursor) {
        eligible(user, organization);
        var options = new ArrayList<IntakeOption>();
        for (var view : currentPolicies(organization)) {
            for (var rule : (JsonNode) view.get("rules")) {
                String project = rule.path("project").asText();
                if ("LEARNING_TASK".equals(project)) continue;
                var plan = new RevisionReference((String) view.get("planId"), (String) view.get("revisionId"));
                var events = rule.get("acceptedEventTypes");
                List<String> eventTypes = null;
                if (events != null && events.isArray()) {
                    var values = new ArrayList<String>();
                    events.forEach(node -> values.add(node.textValue()));
                    eventTypes = values;
                }
                options.add(new IntakeOption(project, organization, plan, (String) view.get("planName"),
                        "COMPETITION".equals(project) ? "COMPETITION_CLAIM" : "SERVICE_PROPOSAL",
                        rule.path("evidenceRequirements").textValue(), eventTypes));
            }
        }
        return page("points-intake", user, limit, cursor, organization).sliceResult(options);
    }

    public PageResult<EditionDetail> editions(long actor, boolean admin, String organization, String keyword, int limit, String cursor) {
        if (admin) authorization.read(actor, POINTS_COMPETITION_REVIEW).require(organization);
        else {
            eligible(actor, organization);
            if (currentPolicies(organization).stream().noneMatch(policy -> rule(policy) != null)) throw denied();
        }
        if (keyword != null && keyword.length() > 100) throw invalid("keyword");
        var page = page("competition-editions-" + admin, actor, limit, cursor, organization, keyword);
        return page.fromWindow(store.editions(organization, keyword, page.offset(), page.fetch()).stream().map(row -> json.convertValue(root(row), EditionDetail.class)).toList());
    }

    public PageResult<ClaimDetail> claims(long actor, boolean admin, String organization, int limit, String cursor) {
        String person = admin ? null : authorization.self(actor);
        var scope = admin ? authorization.read(actor, POINTS_COMPETITION_REVIEW).filter(organization) : null;
        var page = page("competition-claims-" + admin, actor, limit, cursor, organization, person);
        return page.fromWindow(store.claims(scope, person, page.offset(), page.fetch()).stream()
                .map(row -> json.convertValue(root(row.representation()), ClaimDetail.class)).toList());
    }

    public ClaimDetail claim(long actor, boolean admin, String claimId) {
        var claim = requireClaim(claimId, false);
        if (admin) authorization.read(actor, POINTS_COMPETITION_REVIEW).require(claim.organization());
        else if (!claim.person().equals(authorization.self(actor))) throw missing();
        return json.convertValue(root(claim.representation()), ClaimDetail.class);
    }

    public JsonNode create(long user, String key, JsonNode body) {
        fields(body, "organizationId", "plan", "registeredEditionId", "eventName", "organizer", "edition", "discipline",
                "occurredOn", "awardedOn", "claimedAward", "description", "fileIds", "eventType");
        String organization = id(body, "organizationId");
        String person = eligible(user, organization);
        var now = clock.now();
        var binding = people.currentAccountBinding(user);
        if (binding == null || !person.equals(binding.personId())) throw denied();
        String membership = people.cycle(person, organization, now);
        var plan = body.path("plan");
        fields(plan, "planId", "revisionId");
        String planId = id(plan, "planId"), revisionId = id(plan, "revisionId");
        choice(body, "claimedAward", Set.copyOf(AWARDS));
        text(body, "description", 2000);
        var fileIds = ids(body, "fileIds", 9);
        if (body.has("occurredOn")) date(text(body, "occurredOn", 10), "occurredOn");
        if (body.has("eventType")) text(body, "eventType", 120);
        var fingerprint = json.createObjectNode().put("bindingId", binding.bindingId()).set("submission", body);
        return command(user, false, "competition-create", organization, key, fingerprint, () -> {
            JsonNode policy = selectedRule(organization, planId, revisionId, true);
            awardDate(body, body.path("claimedAward").asText(), date(optional(body, "occurredOn", 10), "occurredOn"),
                    delta(planId, revisionId), now);
            String eventType = optional(body, "eventType", 120);
            if (body.has("registeredEditionId")) {
                if (body.has("eventName") || body.has("organizer") || body.has("edition") || body.has("discipline"))
                    throw invalid("registeredEditionId");
                var edition = requireEdition(id(body, "registeredEditionId"), organization);
                eventType = edition.path("eventType").asText(null);
            } else {
                text(body, "eventName", 200);
                text(body, "organizer", 200);
                text(body, "edition", 200);
                optional(body, "discipline", 200);
            }
            requireEventType(policy, eventType);
            String claim = id();
            var value = wire("claimId", claim, "version", "1", "personId", person, "submittedUserId", Long.toString(user),
                    "submittedBindingId", binding.bindingId(), "membershipId", membership, "submittedAt", wireTime(now),
                    "submission", body, "status", "PENDING");
            store.insertClaim(new Claim(claim, organization, person, "PENDING", 1, now, json.valueToTree(value).toString()));
            materials.bindCompetition(user, binding.bindingId(), claim, fileIds);
            return value;
        });
    }

    public JsonNode close(long user, String claimId, String key, JsonNode body) {
        fields(body, "reason");
        String reason = text(body, "reason", 1000);
        String person = authorization.self(user);
        var claim = requireClaim(claimId, true);
        if (!person.equals(claim.person())) throw missing();
        return command(user, false, "competition-close", claimId, key, body, () -> {
            pending(claim);
            return finish(claim, user, "CLOSED", reason, clock.now(), null);
        });
    }

    public JsonNode review(long actor, String claimId, String key, JsonNode body) {
        var grant = authorization.begin(actor);
        var claim = requireClaim(claimId, true);
        authorization.requireWrite(grant, claim.organization(), POINTS_COMPETITION_REVIEW);
        var original = root(claim.representation());
        if (Long.toString(actor).equals(original.path("submittedUserId").asText())) throw denied();
        authorization.independentActor(actor, claim.person());
        return command(actor, true, "competition-review", claimId, key, body, () -> {
            pending(claim);
            verifyVersion(body, claim.version());
            String action = choice(body, "decision", Set.of("APPROVE", "REJECT"));
            String reason = text(body, "reason", 2000);
            var now = clock.now();
            Record recognized = null;
            if ("APPROVE".equals(action)) {
                fields(body, "decision", "expectedVersion", "editionId", "edition", "award", "reason", "occurredOn", "awardedOn");
                recognized = approve(actor, claim, original, body, reason, now);
            } else {
                fields(body, "decision", "expectedVersion", "reason");
            }
            String state = recognized == null ? "REJECTED" : "APPROVED";
            var response = finish(claim, actor, state, reason, now, recognized == null ? null : recognized.id());
            notices.enqueueCompetition(claimId, claim.person(), state, now);
            return response;
        });
    }

    private Record approve(long actor, Claim claim, JsonNode original, JsonNode body, String reason, LocalDateTime now) {
        proposals.eligibleStage(claim.person(), now);
        if (!acceptance.qualified(claim.organization())
                || !people.sameCycle(claim.person(), claim.organization(), original.path("membershipId").asText(), now))
            throw conflict("points-policy-mismatch", "申报的原受理成员周期已经变化");
        var submission = original.path("submission");
        for (String file : ids(submission, "fileIds", 9))
            materials.requireCompetitionMaterial(file, claim.id(), numericId(original.path("submittedUserId").asText()));
        var reference = submission.path("plan");
        var rule = selectedRule(claim.organization(), reference.path("planId").asText(), reference.path("revisionId").asText(), false);
        if (body.has("editionId") == body.has("edition")) throw invalid("editionId");
        var edition = body.has("editionId") ? requireEdition(id(body, "editionId"), claim.organization())
                : registerEdition(claim.organization(), body.path("edition"));
        requireEventType(rule, edition.path("eventType").asText(null));
        String editionId = edition.path("editionId").asText();
        store.lockEdition(editionId);
        String award = choice(body, "award", Set.copyOf(AWARDS));
        var occurredOn = date(text(body, "occurredOn", 10), "occurredOn");
        if (occurredOn.isAfter(shanghaiDate(now))) throw invalid("occurredOn");
        var awarded = awardDate(body, award, occurredOn,
                delta(reference.path("planId").asText(), reference.path("revisionId").asText()), now);
        var row = store.personEdition(editionId, claim.person());
        if (row == null) {
            var newId = id();
            var value = wire("recordId", newId, "edition", edition, "personId", claim.person(), "organizationId",
                    claim.organization(), "occurredOn", occurredOn.toString(), "awardedOn", awarded, "award", award, "status", "EFFECTIVE", "version", "1");
            row = new Record(newId, editionId, claim.organization(), claim.person(), occurredOn, 1, json.valueToTree(value).toString());
            store.insertRecord(row);
            append(row, actor, now, "RECOGNIZE", award, claim.id(), reason, awarded);
        } else {
            var previous = root(row.representation());
            if (!"EFFECTIVE".equals(previous.path("status").asText()) || !row.occurredOn().equals(occurredOn))
                throw conflict("competition-record-conflict", "赛事认定已撤销或参赛日期不一致");
            String priorAward = previous.path("award").asText();
            String recognizedAward = AWARDS.indexOf(award) > AWARDS.indexOf(priorAward) ? award : priorAward;
            var priorDate = previous.path("awardedOn").asText(null);
            boolean replace = !priorAward.equals(recognizedAward) || award.equals(priorAward) && awarded != null
                    && (priorDate == null || awarded.compareTo(priorDate) < 0);
            row = change(row, "EFFECTIVE", recognizedAward, replace ? awarded : priorDate);
            append(row, actor, now, "CORRECT", award, claim.id(), reason, awarded);
        }
        store.link(id(), reference.path("planId").asText(), reference.path("revisionId").asText(), row.id(), claim.id());
        return row;
    }

    public PointMaterial.Access fileAccess(long actor, String claimId, String file) {
        var decision = authorization.begin(actor);
        var claim = requireClaim(claimId, false);
        authorization.requireWrite(decision, claim.organization(), POINTS_COMPETITION_REVIEW);
        long owner = claimMaterial(claim, file);
        return materials.competitionAccess(actor, file, claimId, owner, true);
    }

    private long claimMaterial(Claim claim, String file) {
        var evidence = root(claim.representation());
        if (!ids(evidence.path("submission"), "fileIds", 9).contains(file)) throw missing();
        return numericId(evidence.path("submittedUserId").asText());
    }

    public PageResult<CompetitionRecordDetail> records(long actor, String organization, String person, String edition, int limit, String cursor) {
        var scope = authorization.read(actor, POINTS_COMPETITION_REVIEW).filter(organization);
        var page = page("competition-records", actor, limit, cursor, organization, person, edition);
        return page.fromWindow(store.records(scope, person, edition, page.offset(), page.fetch()).stream()
                .map(row -> json.convertValue(root(row.representation()), CompetitionRecordDetail.class)).toList());
    }

    public CompetitionHistory record(long actor, String id) {
        var row = requireRecord(id, false);
        authorization.read(actor, POINTS_COMPETITION_REVIEW).require(row.organization());
        return new CompetitionHistory(json.convertValue(root(row.representation()), CompetitionRecordDetail.class),
                store.history(row.id()).stream().map(event -> json.convertValue(root(event), RecordEvent.class)).toList());
    }

    public JsonNode correct(long actor, String id, String key, JsonNode body) {
        var decision = authorization.begin(actor);
        var row = requireRecord(id, true);
        authorization.requireWrite(decision, row.organization(), POINTS_COMPETITION_REVIEW);
        authorization.independentActor(actor, row.person());
        return command(actor, true, "competition-correct", id, key, body, () -> correctLocked(actor, row, body));
    }

    public void correctAppeal(long actor, String id, String person, String org, JsonNode body) {
        var row = requireRecord(id, true);
        if (!row.person().equals(person) || !row.organization().equals(org)) throw missing();
        authorization.independentActor(actor, person);
        correctLocked(actor, row, body);
    }

    private Map<String,Object> correctLocked(long actor, Record row, JsonNode body) {
            verifyVersion(body, row.version());
            if (!"EFFECTIVE".equals(root(row.representation()).path("status").asText()))
                throw conflict("competition-record-conflict", "赛事认定已撤销");
            String reason = text(body, "reason", 2000);
            String action = choice(body, "action", Set.of("CORRECT", "REVOKE"));
            boolean revoke = "REVOKE".equals(action);
            if (revoke) fields(body, "action", "expectedVersion", "reason");
            else fields(body, "action", "expectedVersion", "award", "awardedOn", "reason");
            String award = revoke ? root(row.representation()).path("award").asText() : choice(body, "award", Set.copyOf(AWARDS));
            var now = clock.now();
            var awarded = revoke ? root(row.representation()).path("awardedOn").asText(null)
                    : awardDate(body, award, row.occurredOn(), store.deltaPolicy(row.id()), now);
            var changed = change(row, revoke ? "REVOKED" : "EFFECTIVE", award, awarded);
            append(changed, actor, now, action, revoke ? null : award, null, reason, awarded);
            return history(changed);
    }

    private String eligible(long user, String organization) {
        String person = authorization.self(user);
        var now = clock.now();
        proposals.eligibleStage(person, now);
        if (people.cycle(person, organization, now) == null || !acceptance.qualified(organization)) throw denied();
        return person;
    }

    public boolean hasHistory(String organization) {
        return store.hasHistory(organization);
    }

    public boolean acceptsCompetition(String organization) {
        return currentPolicies(organization).stream().anyMatch(policy -> rule(policy) != null)
                && acceptance.qualified(organization);
    }

    private List<Map<String,Object>> currentPolicies(String organization) {
        var result = new ArrayList<Map<String,Object>>();
        var today = shanghaiDate(clock.now());
        for (int offset = 0; ; offset += 100) {
            var page = plans.plans(Set.of(organization), offset, 100);
            for (var plan : page) {
                if (!"ACTIVE".equals(plan.status())) continue;
                var revisions = plans.effectiveThrough(plan.id(), today);
                if (!revisions.isEmpty()) result.add(planService.view(plan, revisions.get(0)));
            }
            if (page.size() < 100) return result;
        }
    }

    private JsonNode selectedRule(String organization, String planId, String revisionId, boolean active) {
        var plan = planService.requirePlan(planId, active);
        if (!organization.equals(plan.organization())) throw missing();
        if (active) {
            var revisions = plans.effectiveThrough(planId, shanghaiDate(clock.now()));
            if (!"ACTIVE".equals(plan.status()) || revisions.isEmpty() || !revisionId.equals(revisions.get(0).id()))
                throw conflict("points-policy-mismatch", "所选积分规则当前不可用");
        }
        var rule = rule(planService.view(plan, planService.requireRevision(planId, revisionId)));
        if (rule == null) throw conflict("points-policy-mismatch", "所选积分规则未启用竞赛");
        return rule;
    }

    private static JsonNode rule(Map<String,Object> view) {
        for (var item : (JsonNode) view.get("rules"))
            if ("COMPETITION".equals(item.path("project").asText())) return item;
        return null;
    }

    private static void requireEventType(JsonNode rule, String eventType) {
        var allowed = rule.path("acceptedEventTypes");
        if (allowed.isEmpty()) return;
        for (var value : allowed) if (value.asText().equals(eventType)) return;
        throw conflict("points-policy-mismatch", "赛事类型不符合所选积分规则");
    }

    private JsonNode registerEdition(String organization, JsonNode input) {
        fields(input, "organizationId", "name", "organizer", "edition", "discipline", "eventType");
        if (!organization.equals(id(input, "organizationId"))) throw missing();
        String name = text(input, "name", 200), organizer = text(input, "organizer", 200), edition = text(input, "edition", 200);
        String discipline = optional(input, "discipline", 200), type = optional(input, "eventType", 120);
        String key = hash(json.valueToTree(List.of(name, organizer, edition, discipline == null ? "" : discipline).stream()
                .map(s -> s.strip().toLowerCase(Locale.ROOT)).toList()).toString());
        String id = id();
        var representation = wire("editionId", id, "organizationId", organization, "name", name, "organizer", organizer,
                "edition", edition, "discipline", discipline, "eventType", type);
        store.registerEdition(id, organization, key, json.valueToTree(representation).toString());
        return root(store.matchingEdition(organization, key));
    }

    private JsonNode requireEdition(String id, String organization) {
        String stored = store.edition(id);
        if (stored == null) throw missing();
        var edition = root(stored);
        if (!organization.equals(edition.path("organizationId").asText())) throw missing();
        return edition;
    }

    private Claim requireClaim(String id, boolean lock) {
        var row = store.claim(id, lock);
        if (row == null) throw missing();
        return row;
    }

    private Record requireRecord(String id, boolean lock) {
        var row = store.record(id, lock);
        if (row == null) throw missing();
        return row;
    }

    private Map<String,Object> finish(Claim row, long actor, String state, String reason, LocalDateTime now, String record) {
        var value = (ObjectNode) root(row.representation());
        value.put("status", state).put("version", Long.toString(row.version() + 1))
                .put("decidedByUserId", Long.toString(actor)).put("decidedAt", wireTime(now)).put("decisionReason", reason);
        if (record != null) value.put("recordId", record);
        store.updateClaim(new Claim(row.id(), row.organization(), row.person(), state, row.version() + 1, row.submittedAt(), value.toString()));
        return map(value.toString());
    }

    private boolean delta(String plan, String revision) {
        return "UPGRADE_DELTA".equals(planService.policy(planService.requireRevision(plan, revision))
                .path("settings").path("awardPeriod").asText());
    }

    private static String awardDate(JsonNode body, String award, LocalDate participation, boolean delta, LocalDateTime now) {
        if (!body.has("awardedOn")) {
            if (delta && !"PARTICIPATION".equals(award)) throw invalid("awardedOn");
            return null;
        }
        var day = date(text(body, "awardedOn", 10), "awardedOn");
        if ("PARTICIPATION".equals(award) || day.isAfter(shanghaiDate(now))
                || participation != null && day.isBefore(participation)) throw invalid("awardedOn");
        return day.toString();
    }

    private Record change(Record row, String state, String award, String awarded) {
        var value = (ObjectNode) root(row.representation());
        if (awarded == null) value.remove("awardedOn");
        else value.put("awardedOn", awarded);
        value.put("status", state).put("award", award).put("version", Long.toString(row.version() + 1));
        var changed = new Record(row.id(), row.edition(), row.organization(), row.person(), row.occurredOn(), row.version() + 1, value.toString());
        store.updateRecord(changed);
        return changed;
    }

    private void append(Record row, long actor, LocalDateTime now, String action, String award, String claim, String reason, String awarded) {
        var event = wire("version", Long.toString(row.version()), "actorUserId", Long.toString(actor), "recordedAt", wireTime(now),
                "action", action, "award", award, "awardedOn", awarded, "claimId", claim, "reason", reason);
        store.decision(row.id(), row.version(), json.valueToTree(event).toString());
    }

    private Map<String,Object> history(Record row) {
        return wire("record", root(row.representation()), "history", store.history(row.id()).stream().map(this::root).toList());
    }

    private JsonNode command(long actor, boolean admin, String operation, String target, String key, JsonNode body,
                             Supplier<Map<String,Object>> work) {
        return PointsCommandReceipts.execute(clock, json, actor, admin ? "ADMIN" : "USER", operation, target, key, body, work, true);
    }

    private static void pending(Claim claim) {
        if (!"PENDING".equals(claim.status())) throw conflict("points-state-conflict", "竞赛申报已处理");
    }

    private static void verifyVersion(JsonNode body, long version) {
        if (!Long.toString(version).equals(text(body, "expectedVersion", 128)))
            throw conflict("points-stale-version", "竞赛记录版本已变化");
    }

    private static String optional(JsonNode input, String field, int max) {
        return input.has(field) ? text(input, field, max) : null;
    }

    private JsonNode root(String value) {
        try {
            return json.readTree(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unreadable competition facts", failure);
        }
    }

    private Map<String,Object> map(String value) {
        return json.convertValue(root(value), new com.fasterxml.jackson.core.type.TypeReference<>() {});
    }
}
