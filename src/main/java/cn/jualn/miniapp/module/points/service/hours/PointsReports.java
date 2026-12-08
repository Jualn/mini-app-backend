package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.PointsProblems;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.OrganizationFact;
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
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursAuthorization.Duty.*;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.*;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursService.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class PointsReports {
    private static final String PERSON_HISTORY = "PERSON_HISTORY";
    private final ServiceHoursMapper store;
    private final ServiceHoursService core;
    private final ServiceHoursAuthorization authorization;
    private final PersonBusinessScopes people;
    private final ObjectMapper json;
    private final PointsPlanService plans;
    private final PointsQueryService queries;
    private final CompetitionClaims competitions;

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Map<String,Object> organizations(long actor, String duty, int limit, String cursor) {
        ServiceHoursAuthorization.Duty permission;
        try {
            permission = ServiceHoursAuthorization.Duty.valueOf(duty);
        } catch (IllegalArgumentException failure) {
            throw invalid("dutyCode");
        }
        var scope = authorization.read(actor, permission);
        people.lock(false);
        var organizations = (scope.platform() ? people.allOrganizations() : scope.organizations()).stream()
                .distinct()
                .map(this::organizationFact)
                .filter(org -> selectable(permission, org))
                .sorted(Comparator.comparing(OrganizationFact::name)
                        .thenComparing(OrganizationFact::organizationId))
                .map(org -> wire("organizationId", org.organizationId(), "name", org.name())).toList();
        return page("service-organization-options", actor, limit, cursor, duty).slice(organizations);
    }

    private OrganizationFact organizationFact(String id) {
        var organization = people.organizationFact(id);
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

    public Map<String,Object> candidates(long actor, String planId, String organization, String recordBasis, String rosterBasis,
                                  LocalDate from, LocalDate through, String keyword, int limit, String cursor) {
        authorization.read(actor, duty(recordBasis)).require(organization);
        people.lock(false);
        reportPlan(planId, organization, recordBasis, from, through);
        var candidates = population(organization, rosterBasis, from, through).stream()
                .map(person -> wire("personId", person, "displayName", core.personName(person)))
                .filter(row -> keyword == null || row.get("displayName").toString().contains(keyword))
                .toList();
        return page("points-report-person-options", actor, limit, cursor, planId, organization, recordBasis,
                rosterBasis, from, through, keyword).slice(candidates);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public JsonNode create(long actor, String key, JsonNode body) {
        fields(body, "planId", "organizationId", "period", "rosterBasis", "recordBasis", "personIds");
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
            var candidates = population(organization, rosterBasis, from, through);
            if ("EXPLICIT".equals(rosterBasis) && !candidates.containsAll(requested)) throw missing();
            var selected = requested.isEmpty() ? candidates
                    : candidates.stream().filter(Set.copyOf(requested)::contains).toList();
            var rows = new ArrayList<Map<String,Object>>();
            long excluded = 0;
            for (int offset = 0; offset < selected.size(); offset += 250) {
                var people = selected.subList(offset, Math.min(selected.size(), offset + 250));
                var scores = queries.reportScores(plan, Set.copyOf(people), PERSON_HISTORY.equals(basis) ? null : organization,
                        from, through);
                for (String person : people) {
                    var score = scores.get(person);
                    excluded += score.excluded();
                    rows.add(wire("personId", person, "displayName", core.personName(person),
                            "totalPoints", score.total(), "projects", score.projects()));
                }
            }
            String report = id();
            var specification = wire("reportId", report, "criteria", body, "generatedAt",
                    wireTime(store.now()), "rowCount", rows.size(), "excludedPartialPeriodCount", BigInteger.valueOf(excluded));
            store.insertReport(report, organization, basis, actor, json.valueToTree(specification).toString());
            for (int start = 0; start < rows.size(); start += 250) {
                var batch = new ArrayList<ServiceHoursMapper.ReportRow>();
                for (int index = start; index < Math.min(rows.size(), start + 250); index++) {
                    batch.add(new ServiceHoursMapper.ReportRow(index + 1, json.valueToTree(rows.get(index)).toString()));
                }
                store.insertReportRows(report, batch);
            }
            return specification;
        }, true);
    }

    public Map<String,Object> get(long actor, String report) {
        return parse(authorized(actor, report).specification());
    }

    public Map<String,Object> rows(long actor, String report, int limit, String cursor) {
        authorized(actor, report);
        var page = page("points-report-rows", actor, limit, cursor, report);
        return page.result(store.reportRows(report, page.offset(), page.fetch()).stream().map(this::parse).toList());
    }

    public byte[] export(long actor, String report) {
        var metadata = parse(authorized(actor, report).specification());
        return ServiceHoursWorkbook.report(metadata, store.reportRows(report, null, null).stream().map(this::parse).toList());
    }

    private ServiceHoursMapper.Report authorized(long actor, String report) {
        var row = store.report(report);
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
        if (PERSON_HISTORY.equals(basis)) queries.requireHistoricalPolicy(plan, from, through);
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
