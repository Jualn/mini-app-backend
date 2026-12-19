package cn.jualn.miniapp.module.authorization.service.access;

import cn.jualn.miniapp.module.authorization.model.RbacQueryResults;
import cn.jualn.miniapp.module.person.api.PersonBusinessScope;
import cn.jualn.miniapp.module.authorization.service.access.DutySummary.DutySummaryItem;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Read-side admin context; all current facts and expiry boundaries share the original gate and snapshot. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class DutyCapabilityQueries {
    private final RbacMapper rbac;
    private final UnifiedMapper mapper;
    private final RbacAuthorizationReader authorization;
    private final RbacCatalog catalog;
    private final UnifiedDutyCatalog duties;
    private final UnifiedDutyReader reader;
    private final PersonBusinessScopes persons;

    public record AdminContext(RbacQueryResults.Capabilities capabilities,
                               List<String> effectiveDutyCodes, boolean hasDelegationHistory) {}

    // One gate, actor and evaluation instant for grants, scope boundaries and duty flags.
    public AdminContext adminContext(long actor) {
        persons.lock(false);
        var at = rbac.now();
        var decision = authorization.readCurrent(actor, at);
        var base = RbacQueryService.projectCapabilities(decision);
        if (!decision.canUseAdmin()) return new AdminContext(base, List.of(), false);
        var codes = duties.templates().stream().map(template -> template.dutyCode()).distinct().toList();
        var summary = evaluateDuties(decision, codes, persons.forUser(actor), at, base.refreshAfter());
        var effective = summary.items().stream().filter(DutySummaryItem::effective)
                .map(DutySummaryItem::dutyCode).toList();
        boolean history = mapper.hasDelegationHistory(actor);
        if (!summary.refreshAfter().isAfter(rbac.now())) throw AdminQuery.unavailable();
        return new AdminContext(new RbacQueryResults.Capabilities(decision, summary.refreshAfter()), effective, history);
    }

    private record EvaluatedDuties(LocalDateTime refreshAfter, List<DutySummaryItem> items) {}

    private EvaluatedDuties evaluateDuties(RbacModels.Decision currentDecision, List<String> requested,
            List<PersonBusinessScope> rows,
            LocalDateTime at, LocalDateTime limit) {
        var refresh = limit;
        var items = new ArrayList<DutySummaryItem>();
        var byDuty = rows.stream().filter(row -> row.dutyCode() != null).collect(java.util.stream.Collectors.groupingBy(
                PersonBusinessScope::dutyCode));
        for (var code : requested) {
            boolean effective = reader.managementOwner(currentDecision, code) != null;
            if (duties.supported(code)) {
                for (var scope : byDuty.getOrDefault(code, List.of())) {
                    // Evaluate every source even after finding a match.
                    boolean current = "EFFECTIVE".equals(reader.reason(scope, at));
                    effective = effective || current;
                    refresh = reader.refreshBoundary(scope, at, refresh);
                }
            }
            items.add(new DutySummaryItem(code, effective));
        }
        return new EvaluatedDuties(refresh, items);
    }

    public DutySummary dutySummary(long actor, List<String> requested) {
        AdminQuery.validate(requested, "dutyCode", 32);
        for (var code : requested) {
            if (duties.templates().stream().noneMatch(template -> template.dutyCode().equals(code))) {
                throw AdminQuery.invalid("dutyCode");
            }
        }
        try {
            // The gate, subject, directory versions and proofs all share this transaction snapshot.
            persons.lock(false);
            var at = rbac.now();
            var subject = rbac.subject(actor);
            if (subject == null || !RbacAuthorizationReader.accountEligible(subject, at)) {
                throw new ContractProblemException(HttpStatus.UNAUTHORIZED, "/problems/admin-authentication-required", "Management session required");
            }
            if (subject.getSource() == null || !Set.of("ASSIGNMENT").contains(subject.getSource())) {
                throw AdminQuery.unavailable();
            }
            var permissions = rbac.permissions();
            var roles = rbac.roles();
            catalog.verify(permissions, roles, rbac.members());
            var version = reader.runtimeVersion(catalog.runtimeVersion(permissions, roles));
            var rows = persons.forUser(actor);
            var currentDecision = authorization.readCurrent(actor, at);
            var summary = evaluateDuties(currentDecision, requested, rows, at, at.plusSeconds(60));
            var refresh = summary.refreshAfter();
            var items = summary.items();
            if (subject.getVersion() == null || subject.getVersion().isBlank() || !refresh.isAfter(rbac.now())) {
                throw AdminQuery.unavailable();
            }
            return new DutySummary(Long.toString(actor), subject.getVersion(), version,
                    RbacTime.wire(at), RbacTime.wire(refresh), List.copyOf(items));
        } catch (RuntimeException failure) {
            AdminQuery.rethrowAuthentication(failure);
            throw AdminQuery.unavailable();
        }
    }

}
