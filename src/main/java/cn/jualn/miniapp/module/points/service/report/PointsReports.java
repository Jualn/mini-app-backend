package cn.jualn.miniapp.module.points.service.report;

import cn.jualn.miniapp.module.person.api.OrganizationFact;
import cn.jualn.miniapp.module.points.model.PointsPersonLabel;
import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import static cn.jualn.miniapp.module.points.model.PointsPage.page;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.competition.CompetitionClaims;
import cn.jualn.miniapp.module.points.service.entry.PointsScoring;
import static cn.jualn.miniapp.module.points.service.plan.PointsPopulation.*;
import cn.jualn.miniapp.module.points.service.export.ServiceHoursWorkbook;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanRules;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import cn.jualn.miniapp.module.points.service.receipt.PointsCommandReceipts;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.PointsReportMapper;
import cn.jualn.miniapp.module.points.model.PointsProblems;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.Set;

import static cn.jualn.miniapp.common.exception.ContractProblemException.conflict;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.missing;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static cn.jualn.miniapp.module.points.model.PointsJsonFields.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.*;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.hash;
import static cn.jualn.miniapp.module.points.model.receipt.PointsFingerprint.canonical;
import static cn.jualn.miniapp.module.points.model.receipt.PointsSnapshotFields.wire;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class PointsReports {
    private static final String PERSON_HISTORY = "PERSON_HISTORY";
    private final ServiceHoursMapper store;
    private final PointsReportMapper reportMapper;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;
    private final PointsPlanService plans;
    private final PointsScoring scoring;
    private final CompetitionClaims competitions;

    public record OrganizationOption(String organizationId, String name) {}
    public record ReportTemplate(String templateId, String version, Map<String,Object> definition) {}

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public PageResult<OrganizationOption> organizations(long actor, String duty, int limit, String cursor) {
        ServiceHoursAuthorization.Duty permission;
        try {
            permission = ServiceHoursAuthorization.Duty.valueOf(duty);
        } catch (IllegalArgumentException failure) {
            throw invalid("dutyCode");
        }
        var scope = authorization.read(actor, permission);
        people.lock(false);
        var ids = (scope.platform() ? people.allOrganizations() : scope.organizations()).stream().distinct().toList();
        var facts = people.organizationFacts(ids);
        var organizations = ids.stream()
                .map(id -> requireOrganization(facts.get(id)))
                .filter(org -> selectable(permission, org))
                .sorted(Comparator.comparing(OrganizationFact::name)
                        .thenComparing(OrganizationFact::organizationId))
                .map(org -> new OrganizationOption(org.organizationId(), org.name())).toList();
        return page("service-organization-options", actor, limit, cursor, duty).sliceResult(organizations);
    }

    private OrganizationFact requireOrganization(OrganizationFact organization) {
        if (organization == null || organization.name() == null || organization.name().isBlank() || organization.status() == null)
            throw PointsProblems.unavailable(PointsProblems.Dependency.PERSON_RESOLVER);
        return organization;
    }

    private boolean selectable(ServiceHoursAuthorization.Duty permission, OrganizationFact org) {
        boolean active = "ACTIVE".equals(org.status());
        String id = org.organizationId();
        return switch (permission) {
            case POINTS_POLICY_MANAGE -> active || plans.hasPlans(id);
            case POINTS_COMPETITION_REVIEW -> competitions.hasHistory(id) || active && competitions.acceptsCompetition(id);
            case POINTS_CLASSIFICATION_REVIEW -> plans.hasClassification(id);
            case SERVICE_PROPOSAL_REVIEW -> true;
            default -> active;
        };
    }

    private Map<String, PointsReportMapper.ReportCohort> cohorts(List<String> ids) {
        var result = new HashMap<String, PointsReportMapper.ReportCohort>();
        for (int start = 0; start < ids.size(); start += 250) {
            var window = ids.subList(start, Math.min(start + 250, ids.size()));
            for (var row : reportMapper.reportCohorts(window)) result.put(row.cohortId(), row);
        }
        return result;
    }

    private Map<String, ServiceHoursMapper.Profile> profiles(List<String> ids, String organization, LocalDate day) {
        var result = new HashMap<String, ServiceHoursMapper.Profile>();
        for (int start = 0; start < ids.size(); start += 250) {
            var window = ids.subList(start, Math.min(start + 250, ids.size()));
            for (var row : reportMapper.reportProfiles(window, organization, day)) {
                if (result.containsKey(row.personId()))
                    throw new IllegalStateException("Multiple personnel profiles on the report date");
                result.put(row.personId(), row.profile());
            }
        }
        return result;
    }

    public PageResult<PointsPersonLabel> candidates(long actor, String planId, String organization, String recordBasis, String rosterBasis,
                                  LocalDate from, LocalDate through, String keyword, int limit, String cursor) {
        authorization.read(actor, duty(recordBasis)).require(organization);
        people.lock(false);
        reportPlan(planId, organization, recordBasis, from, through);
        var ids = population(organization, rosterBasis, from, through);
        var names = people.personNames(ids);
        var candidates = ids.stream()
                .map(id -> new PointsPersonLabel(id, names.get(id)))
                .filter(row -> keyword == null || row.displayName().contains(keyword))
                .toList();
        return page("points-report-person-options", actor, limit, cursor, planId, organization, recordBasis,
                rosterBasis, from, through, keyword).sliceResult(candidates);
    }

    private static final Set<String> COLUMNS = Set.of("MAJOR_CLASS", "ADMISSION_YEAR", "STAGE", "COHORT",
            "MINUTES", "COUNT", "PROJECT_POINTS", "TRAINING_RESULT");

    private Map<String,Object> templateReceipt(PointsReportMapper.Template row) {
        return wire("templateId", row.id(), "version", Long.toString(row.version()), "definition", parse(row.definition()));
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public PageResult<ReportTemplate> templates(long actor, String org, String q, int limit, String cursor) {
        var decision = authorization.decision(actor);
        authorization.scope(decision, POINTS_HOURS_REPORT, POINTS_PERSON_HISTORY_REPORT).require(org);
        if (q != null && (q.isBlank() || q.length() > 100)) throw invalid("q");
        var page = page("points-templates", actor, limit, cursor, org, q);
        var rows = new ArrayList<ReportTemplate>();
        int skip = page.offset();
        String after = null;
        int batchSize = 100;
        while (true) {
            var batch = reportMapper.templates(org, after, batchSize);
            for (var row : batch) {
                var definition = parse(row.definition());
                var def = json.valueToTree(definition);
                var basis = def.path("recordBasis").asText();
                if (!authorization.availableScope(decision, duty(basis)).includes(org)) continue;
                if (q != null && !def.path("name").asText().contains(q)) continue;
                if (PERSON_HISTORY.equals(basis)) {
                    var range = period(def);
                    try { reportPlan(row.plan(), org, basis, range[0], range[1]); }
                    catch (cn.jualn.miniapp.common.exception.ContractProblemException failure) {
                        if (failure.getStatus().value() == 409 || failure.getStatus().value() == 403) continue;
                        throw failure;
                    }
                }
                if (skip > 0) {
                    skip--;
                    continue;
                }
                rows.add(new ReportTemplate(row.id(), Long.toString(row.version()), definition));
                if (rows.size() == page.fetch()) return page.fromWindow(rows);
            }
            if (batch.size() < batchSize) return page.fromWindow(rows);
            after = batch.get(batch.size() - 1).id();
        }
    }

    private LocalDate[] period(JsonNode def) {
        var today = shanghaiDate(store.now());
        String mode = choice(def, "periodMode", Set.of("MONTH","QUARTER","YEAR","YEAR_TO_DATE","CUSTOM"));
        if ("CUSTOM".equals(mode) != def.has("period")) throw invalid("period");
        var start = today.withDayOfMonth(1);
        return switch (mode) {
            case "CUSTOM" -> {
                var range = def.path("period");
                fields(range, "from", "through");
                yield new LocalDate[]{date(text(range,"from",10),"from"), date(text(range,"through",10),"through")};
            }
            case "MONTH" -> new LocalDate[]{start, start.plusMonths(1).minusDays(1)};
            case "QUARTER" -> {
                var first = start.minusMonths((start.getMonthValue()-1)%3);
                yield new LocalDate[]{first, first.plusMonths(3).minusDays(1)};
            }
            default -> new LocalDate[]{today.withDayOfYear(1), "YEAR".equals(mode) ? today.withMonth(12).withDayOfMonth(31) : today};
        };
    }

    public JsonNode saveTemplate(long actor, String templateId, String key, JsonNode body) {
        if (templateId != null) fields(body, "expectedVersion", "definition");
        var def = templateId == null ? body : body.path("definition");
        fields(def, "name","organizationId","planId","population","rosterBasis","personIds","recordBasis",
                "periodMode","period","projects","columns");
        text(def, "name", 100);
        var org = id(def, "organizationId");
        var plan = id(def, "planId");
        var basis = text(def, "recordBasis", 32);
        var decision = authorization.begin(actor);
        authorization.requireWrite(decision, org, duty(basis));
        var prior = templateId == null ? null : reportMapper.template(templateId, true);
        if (templateId != null) {
            if (prior == null || !org.equals(prior.organization()) || !plan.equals(prior.plan())) throw missing();
            authorization.requireWrite(decision, org, duty((String) parse(prior.definition()).get("recordBasis")));
        }
        return PointsCommandReceipts.execute(store, json, actor, "ADMIN", prior == null ? "points-template-create" :
                "points-template-revise", prior == null ? org : templateId, key, body, () -> {
            if (prior != null && !Long.toString(prior.version()).equals(text(body, "expectedVersion", 128)))
                throw conflict("points-stale-version", "模板已经修订");
            var range = period(def);
            reportPlan(plan, org, basis, range[0], range[1]);
            var roster = choice(def, "rosterBasis", Set.of("CURRENT_MEMBERS","MEMBERS_DURING_PERIOD","EXPLICIT"));
            if ("EXPLICIT".equals(roster) != def.has("personIds")) throw invalid("personIds");
            if (def.has("personIds") && !population(org, roster, range[0], range[1]).containsAll(ids(def,"personIds",1000)))
                throw missing();
            validateSelection(def, plan, org, range[1], true);
            var row = new PointsReportMapper.Template(prior == null ? id() : templateId, org, plan,
                    prior == null ? 1 : prior.version() + 1, def.toString());
            if (prior == null) reportMapper.insertTemplate(row);
            else if (reportMapper.updateTemplate(row) != 1) throw conflict("points-stale-version", "模板已经修订");
            return templateReceipt(row);
        }, true);
    }

    private void validateSelection(JsonNode def, String plan, String org, LocalDate through, boolean template) {
        if ((template || def.has("columns")) && !COLUMNS.containsAll(ids(def, "columns"))) throw invalid("columns");
        if (def.has("population")) {
            var filter = def.path("population");
            PointsPlanRules.population(filter);
            var ids = new ArrayList<String>();
            filter.path("cohortIds").forEach(id -> ids.add(id.asText()));
            var cohorts = cohorts(ids);
            for (var id : ids) {
                var cohort = cohorts.get(id);
                if (cohort == null || !org.equals(cohort.organizationId())) throw missing();
            }
        }
        if (template || def.has("projects")) {
            if (!plans.projectsThrough(plan, through).containsAll(ids(def, "projects", Integer.MAX_VALUE)))
                throw invalid("projects");
        }
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public JsonNode create(long actor, String key, JsonNode body) {
        fields(body, "planId", "organizationId", "period", "rosterBasis", "recordBasis", "personIds",
                "projects", "columns", "templateId", "templateVersion", "rosterOn", "population");
        String planId = id(body, "planId");
        String organization = id(body, "organizationId");
        String basis = text(body, "recordBasis", 32);
        authorization.requireWrite(authorization.begin(actor), organization, duty(basis));
        String rosterBasis = choice(body, "rosterBasis", Set.of("CURRENT_MEMBERS", "MEMBERS_DURING_PERIOD", "EXPLICIT"));
        var period = body.path("period");
        fields(period, "from", "through");
        var from = date(text(period, "from", 10), "from");
        var through = date(text(period, "through", 10), "through");
        checkRange(from, through);
        List<String> requested = body.has("personIds") ? ids(body, "personIds", 1000) : List.of();
        if ("EXPLICIT".equals(rosterBasis) && requested.isEmpty()) throw invalid("personIds");
        var plan = reportPlan(planId, organization, basis, from, through);
        return PointsCommandReceipts.execute(store, json, actor, "ADMIN", "points-create-report", planId, key, body, () -> {
            validateSelection(body, planId, organization, through, false);
            if (body.has("templateId") != body.has("templateVersion")) throw invalid("templateId");
            if (body.has("templateId")) {
                var template = reportMapper.template(id(body, "templateId"), true);
                if (template == null || !planId.equals(template.plan()) || !organization.equals(template.organization())) throw missing();
                if (!Long.toString(template.version()).equals(text(body, "templateVersion", 128)))
                    throw conflict("points-stale-version", "模板已经修订");
                var def = json.valueToTree(parse(template.definition()));
                for (String field : List.of("population","rosterBasis","personIds","recordBasis","projects","columns"))
                    if (!def.path(field).equals(body.path(field))) throw invalid(field);
                if (def.has("period") && !def.path("period").equals(period)) throw invalid("period");
            }
            var day = body.has("rosterOn") ? date(text(body, "rosterOn", 10), "rosterOn") : shanghaiDate(store.now());
            var candidates = population(organization, rosterBasis, from, through);
            if (body.has("rosterOn")) {
                var onDay = people.historicalMembers(organization, start(day), start(day.plusDays(1)));
                candidates = "CURRENT_MEMBERS".equals(rosterBasis) ? onDay : candidates.stream().filter(Set.copyOf(onDay)::contains).toList();
            }
            if ("EXPLICIT".equals(rosterBasis) && !candidates.containsAll(requested)) throw missing();
            var selected = requested.isEmpty() ? candidates
                    : candidates.stream().filter(Set.copyOf(requested)::contains).toList();
            var profiles = profiles(selected, organization, day);
            if (selected.stream().anyMatch(person -> unknown(body.path("population"),profiles.get(person))))
                throw conflict("points-state-conflict","名册筛选所需的人员资料待核对");
            selected = selected.stream().filter(person -> matches(body.path("population"),person,profiles.get(person))).toList();
            return display(snapshot(actor, body, selected, profiles, plan, from, through, null, true));
        }, true);
    }

    public Map<String,Object> refresh(long actor, String reportId, boolean persist) {
        var source = reportMapper.report(reportId);
        if (source == null || !"ORIGIN_ORGANIZATION".equals(source.recordBasis())) throw missing();
        JsonNode body = json.valueToTree(parse(source.specification()).get("criteria"));
        var from = LocalDate.parse(body.at("/period/from").asText());
        var through = LocalDate.parse(body.at("/period/through").asText());
        var plan = reportPlan(id(body, "planId"), source.organization(), source.recordBasis(), from, through);
        var frozen = reportMapper.reportRows(reportId, null, null).stream().map(this::parse).toList();
        var ids = frozen.stream().map(row -> row.get("personId").toString()).toList();
        return snapshot(actor, body, ids, Map.of(), plan, from, through, frozen, persist);
    }

    private static PointsScoring.Selection scoreSelection(JsonNode criteria) {
        Set<String> projects = null;
        if (criteria.has("projects")) {
            projects = new java.util.HashSet<>();
            for (var project : criteria.path("projects")) projects.add(project.asText());
        }
        return new PointsScoring.Selection(projects, "MEMBERS_DURING_PERIOD".equals(criteria.path("rosterBasis").asText()));
    }

    private Map<String,Object> snapshot(long actor, JsonNode body, List<String> selected,
            Map<String,ServiceHoursMapper.Profile> profiles, cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Plan plan,
            LocalDate from, LocalDate through, List<Map<String,Object>> frozen, boolean persist) {
            String basis = body.path("recordBasis").asText(), organization = plan.organization();
            var rows = new ArrayList<Map<String,Object>>();
            var revisions = new java.util.TreeSet<String>();
            var sources = new ArrayList<String>();
            var evidence = new ArrayList<String>();
            long excluded = 0, unresolved = 0, identities = 0, learning = 0;
            var selection = scoreSelection(body);
            var names = people.personNames(selected);
            var cohortIds = profiles.values().stream().filter(Objects::nonNull)
                    .map(ServiceHoursMapper.Profile::cohortId)
                    .filter(Objects::nonNull).distinct().toList();
            var cohorts = cohorts(body.has("columns") && includes(body, "columns", "COHORT") ? cohortIds : List.of());
            for (int offset = 0; offset < selected.size(); offset += 250) {
                var people = selected.subList(offset, Math.min(selected.size(), offset + 250));
                var scores = scoring.scoreByPerson(plan, Set.copyOf(people), PERSON_HISTORY.equals(basis) ? null : organization,
                        from, through, selection);
                for (String person : people) {
                    var score = scores.get(person);
                    excluded += score.excluded();
                    unresolved += score.unresolved();
                    identities += score.identities();
                    sources.addAll(score.sources());
                    learning += score.learning();
                    evidence.add(json.valueToTree(score.evidence()).toString());
                    revisions.addAll(score.revisions());
                    var row = wire("personId", person, "displayName", names.get(person),
                            "totalPoints", score.total(), "projects", score.projects());
                    var p = profiles.get(person);
                    if (p != null && body.has("columns")) {
                        if (p.admissionYear() != null && includes(body,"columns","ADMISSION_YEAR")) row.put("admissionYear",p.admissionYear());
                        if (p.stageId() != null && includes(body,"columns","STAGE")) row.put("stageId",p.stageId());
                        if (p.majorClass() != null && includes(body,"columns","MAJOR_CLASS")) row.put("majorClass",p.majorClass());
                        if (p.cohortId() != null && includes(body,"columns","COHORT")) row.put("cohort",cohorts.get(p.cohortId()));
                    }
                    if (frozen != null) {
                        var prior = frozen.get(rows.size());
                        for (String field : List.of("displayName","majorClass","stageId","cohort","admissionYear","trainingResult"))
                            if (prior.containsKey(field)) row.put(field, prior.get(field));
                    }
                    rows.add(row);
                }
            }
            String report = id();
            var specification = wire("reportId", report, "criteria", body, "generatedAt",
                    wireTime(store.now()), "rowCount", rows.size(), "revisionIds", revisions, "unresolvedCount", unresolved, "excludedPartialPeriodCount", BigInteger.valueOf(excluded));
            specification.put("identityCount", identities);
            specification.put("learningCount",learning);
            specification.put("scoreDigest", hash(canonical(json.valueToTree(rows)).toString() + sources));
            if (!persist) return specification;
            reportMapper.insertReport(report, organization, basis, actor, json.valueToTree(specification).toString());
            for (int start = 0; start < rows.size(); start += 250) {
                var batch = new ArrayList<PointsReportMapper.ReportRow>();
                for (int index = start; index < Math.min(rows.size(), start + 250); index++) {
                    batch.add(new PointsReportMapper.ReportRow(index + 1, json.valueToTree(rows.get(index)).toString(),evidence.get(index)));
                }
                reportMapper.insertReportRows(report, batch);
            }
            return specification;
    }

    public Map<String,Object> get(long actor, String report) {
        return display(parse(authorized(actor, report).specification()));
    }

    private Map<String,Object> display(Map<String,Object> metadata) {
        metadata.remove("scoreDigest");
        metadata.remove("identityCount");
        metadata.remove("learningCount");
        return metadata;
    }

    public PageResult<Map<String,Object>> rows(long actor, String report, int limit, String cursor) {
        authorized(actor, report);
        var page = page("points-report-rows", actor, limit, cursor, report);
        return page.fromWindow(reportMapper.reportRows(report, page.offset(), page.fetch()).stream().map(this::parse).toList());
    }

    public byte[] export(long actor, String report) {
        var metadata = get(actor,report);
        return ServiceHoursWorkbook.report(metadata, reportMapper.reportRows(report, null, null).stream().map(this::parse).toList());
    }

    private PointsReportMapper.Report authorized(long actor, String report) {
        var row = reportMapper.report(report);
        if (row == null) throw missing();
        authorization.read(actor, duty(row.recordBasis())).require(row.organization());
        return row;
    }

    private List<String> population(String organization, String rosterBasis, LocalDate from, LocalDate through) {
        checkRange(from, through);
        return switch (rosterBasis) {
            case "CURRENT_MEMBERS" -> people.registeredRoster(organization, people.now()).stream()
                    .map(member -> member.personId()).distinct().sorted().toList();
            case "MEMBERS_DURING_PERIOD", "EXPLICIT" -> people.historicalMembers(organization, start(from), start(through.plusDays(1)));
            default -> throw invalid("rosterBasis");
        };
    }

    private cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.Plan reportPlan(
            String planId, String organization, String basis, LocalDate from, LocalDate through) {
        checkRange(from, through);
        var plan = plans.requirePlan(planId, false);
        if (!plan.organization().equals(organization)) throw missing();
        if (PERSON_HISTORY.equals(basis)) scoring.requireHistoricalPolicy(plan, from, through);
        return plan;
    }

    private static ServiceHoursAuthorization.Duty duty(String basis) {
        return switch (basis) {
            case "ORIGIN_ORGANIZATION" -> POINTS_HOURS_REPORT;
            case PERSON_HISTORY -> POINTS_PERSON_HISTORY_REPORT;
            default -> throw invalid("recordBasis");
        };
    }

    private Map<String,Object> parse(String stored) {
        try {
            return json.readerFor(new TypeReference<Map<String,Object>>() {})
                    .with(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS).readValue(stored);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unreadable points report", failure);
        }
    }
}
