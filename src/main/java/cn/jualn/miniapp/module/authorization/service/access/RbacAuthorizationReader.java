package cn.jualn.miniapp.module.authorization.service.access;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;
import cn.jualn.miniapp.module.authorization.service.evidence.RootGrantEvidence;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;

import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataAccessException;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import cn.jualn.miniapp.module.authorization.model.RbacModels.*;

/**
 * Fresh primary-database transaction per decision; no Session or Redis positive authorization.
 */
@Service
@RequiredArgsConstructor
public class RbacAuthorizationReader {
    private final RbacMapper mapper;
    private final RbacCatalog catalog;
    private UnifiedDutyReader unified;

    @Autowired
    void unified(ObjectProvider<UnifiedDutyReader> provider) {
        this.unified = provider.getIfAvailable();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
    public Decision read(long userId) {
        try {
            return readCurrent(userId, mapper.now());
        } catch (DataAccessException e) {
            throw RbacProblems.unavailable();
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Decision readInTransaction(long userId, LocalDateTime at) {
        try { return readCurrent(userId, at); }
        catch (DataAccessException failure) { throw RbacProblems.unavailable(); }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Decision readInTransaction(long user) { return readCurrent(user,mapper.now()); }

    /** Account-directory projection, evaluated once in the caller's current snapshot. Candidate SQL never grants access. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long,Decision> managementDirectory() {
        var at = mapper.now();
        var candidates = mapper.managementCandidates(at);
        if (candidates.isEmpty()) return Map.of();
        var definitions = definitions();
        var result = new LinkedHashMap<Long, Decision>();
        for (long id : candidates) result.put(id, readCurrent(id, at, definitions));
        return Map.copyOf(result);
    }

    /** Reuse catalog proof within a bounded caller-owned selection; eligibility still uses full current decisions. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, Decision> selectedManagementDirectory(List<Long> users) {
        if (users.isEmpty()) return Map.of();
        if (users.size() > 100) throw new IllegalArgumentException("Bounded management selection required");
        try {
            var at = mapper.now();
            var selected = mapper.selectedManagementCandidates(at, users);
            if (selected.isEmpty()) return Map.of();
            var definitions = definitions();
            var decisions = new LinkedHashMap<Long, Decision>();
            for (long id : selected) decisions.put(id, readCurrent(id, at, definitions));
            return Map.copyOf(decisions);
        } catch (DataAccessException failure) {
            throw RbacProblems.unavailable();
        }
    }

    private record Definitions(Map<String, Definition> permissions, Map<String, Definition> roles, String version) {}

    // Reuse only within one directory evaluation. Subject, assignment and scope checks stay per user.
    private Definitions definitions() {
        var permissions = mapper.permissions();
        var roles = mapper.roles();
        catalog.verify(permissions, roles, mapper.members());
        String version = catalog.runtimeVersion(permissions, roles);
        return new Definitions(index(permissions), index(roles), unified == null ? version : unified.runtimeVersion(version));
    }

    // Governance invokes within its own READ_COMMITTED transaction after taking its mutex.
    Decision readCurrent(long userId, LocalDateTime now) {
        return readCurrent(userId, now, null);
    }

    private Decision readCurrent(long userId, LocalDateTime now, Definitions directory) {
        Subject subject = mapper.subject(userId);
        if (subject == null || subject.getSource() == null || subject.getVersion() == null || subject.getVersion().isBlank())
            throw RbacProblems.unavailable();
        Source source;
        try {
            source = Source.valueOf(subject.getSource());
        } catch (IllegalArgumentException e) {
            throw RbacProblems.unavailable();
        }
        Integer status = subject.getStatus();
        if (status == null || !Set.of(1, 2, 3).contains(status)) throw RbacProblems.unavailable();
        // User restrictions use Beijing business time, independent of the JVM zone.
        // RBAC timestamps are UTC; compare restriction expiry in the User owner's existing time domain.
        boolean eligible = accountEligible(subject, now);
        if (source != Source.ASSIGNMENT) throw RbacProblems.unavailable();
        var definitions = directory == null ? definitions() : directory;
        var permissions = definitions.permissions();
        var roles = definitions.roles();
        List<Grant> grants = new ArrayList<>();
        var assignments = mapper.currentAssignments(userId, now).stream()
                .filter(a -> a.isDutyAssignment() || "ROOT".equals(a.getRoleCode()))
                .toList();
        if (assignments.stream().anyMatch(a->"ROOT".equals(a.getRoleCode())) && mapper.rootUsers().size()!=1) throw RbacProblems.unavailable();
        for (Assignment assignment : assignments) {
            if (retiredPointsRole(assignment, roles)) continue;
            RbacCatalog.Entry role = catalog.role(assignment.getRoleCode());
            if (role == null || !role.namespaces().contains(assignment.getNamespace()) || !"GLOBAL".equals(assignment.getScopeType())
                    || assignment.getGrantedAt() == null || assignment.getVersion() == null
                    || "ROOT".equals(assignment.getRoleCode()) && assignment.getExpiresAt() != null)
                throw RbacProblems.unavailable();
            if (!eligible || !"ACTIVE".equals(assignment.status(now)) || assignment.getGrantedAt().isAfter(now)
                    || !catalog.roleDefined(role.code(), roles, permissions)) continue;
            if ("ROOT".equals(assignment.getRoleCode())) RootGrantEvidence.require(mapper, assignment);
            UnifiedModels.Selection selection = null;
            if (assignment.isDutyAssignment()) {
                if (unified == null) throw RbacProblems.unavailable();
                selection = unified.assignmentSelection(assignment, now);
                if (selection == null) continue;
            }
            List<String> codes = catalog.rolePermissions(role.code(), assignment.getNamespace()).stream()
                    .filter(p -> catalog.permissionDefined(p, permissions)).sorted().toList();
            if (!codes.isEmpty())
                grants.add(new Grant(assignment.getId(), role.code(), assignment.getNamespace(), "GLOBAL", codes, assignment.getExpiresAt(), selection == null ? null : selection.dutyCode(), selection == null ? null : selection.target()));
        }
        return new Decision(userId, source, subject.getVersion(), definitions.version(), now, eligible, grants, catalog.ownerCapabilities(grants, permissions),
                eligible && unified != null && unified.hasAuthority(userId, now));
    }

    private boolean retiredPointsRole(Assignment assignment, Map<String, Definition> persistedRoles) {
        return "POINTS".equals(assignment.getNamespace())
                && Set.of("POINTS_MANAGER", "POINTS_REVIEWER", "POINTS_READER_V1",
                        "SERVICE_HOURS_REPORT_V1", "SERVICE_PERSON_HISTORY_REPORT_V1").contains(assignment.getRoleCode())
                && catalog.role(assignment.getRoleCode()) == null && persistedRoles.containsKey(assignment.getRoleCode());
    }

    boolean platformCapabilityReady(String duty, String namespace, String permission, Decision decision) {
        try {
            var permissions = mapper.permissions();
            var roles = mapper.roles();
            catalog.verify(permissions, roles, mapper.members());
            var definitions = index(permissions);
            boolean root = decision.grants().stream().anyMatch(g -> decision.owns(g.assignmentId()));
            return root ? catalog.supports(namespace, Set.of(permission)) && catalog.permissionDefined(permission, definitions)
                    : unified != null && unified.dutyReady(duty, permissions, roles);
        } catch (DataAccessException e) {
            throw RbacProblems.unavailable();
        }
    }

    public static Map<String, Definition> index(List<Definition> rows) {
        return rows.stream().collect(Collectors.toMap(Definition::getCode, Function.identity()));
    }

    public static boolean accountEligible(Subject subject, LocalDateTime now) {
        if (subject == null || subject.getStatus() == null || !Set.of(1, 2, 3).contains(subject.getStatus()))
            throw RbacProblems.unavailable();
        var accountNow = now.atOffset(ZoneOffset.UTC).atZoneSameInstant(TimeConfig.BUSINESS_ZONE).toLocalDateTime();
        return subject.getDeletedAt() == null && (subject.getStatus() == 1 || subject.getBanExpireAt() != null && !subject.getBanExpireAt().isAfter(accountNow));
    }
}
