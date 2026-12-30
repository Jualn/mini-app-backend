package cn.jualn.miniapp.module.authorization.service.access;

import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

import cn.jualn.miniapp.module.authorization.model.RbacModels.*;

/**
 * Current authorization facade. Business targets are verified by their owning policies.
 */
@Service
@RequiredArgsConstructor
public class CurrentAuthorization {
    private final RbacAuthorizationReader reader;
    private BusinessAuthorizationLease lease;

    @Autowired
    void lease(ObjectProvider<BusinessAuthorizationLease> provider) {
        lease = provider.getIfAvailable();
    }

    public void requireArticle(long user, String permission) {
        java.util.function.Consumer<Decision> check = d -> {
            if (!d.allows(permission, "ARTICLE")) throw ContractProblemException.forbidden("无权限访问");
        };
        if (lease == null) check.accept(reader.read(user));
        else lease.require(user, check);
    }

    public void requireWork(long user, String duty, String namespace, String... permissions) {
        java.util.function.Consumer<Decision> check = d -> {
            if (!d.allowsWork(duty, namespace, permissions)) throw ContractProblemException.forbidden("无权限访问");
        };
        if (lease == null) check.accept(reader.read(user));
        else lease.require(user, check);
    }

    /** Platform business effects need one explicit duty witness or a current ROOT owner capability.
     * GLOBAL alone never supplies a business target. */
    public void requirePlatform(long user, String namespace, String duty, String... permissions) {
        if (permissions.length == 0) throw ContractProblemException.forbidden("无权限访问");
        java.util.function.Consumer<Decision> check = decision -> {
            boolean owner = decision.ownerCapabilities().stream().anyMatch(capability ->
                    decision.owns(capability.rootAssignmentId()) && namespace.equals(capability.namespace())
                    && "GLOBAL".equals(capability.scopeType())
                    && capability.permissionCodes().containsAll(java.util.Arrays.asList(permissions)));
            if (!decision.allowsWork(duty, namespace, permissions) && !owner)
                throw ContractProblemException.forbidden("无权限访问");
        };
        if (lease == null) check.accept(reader.read(user)); else lease.require(user, check);
    }

    public void requirePublishedPlatformDuty(long user, String duty, String namespace, String permission) {
        java.util.function.Consumer<Decision> check = decision -> {
            if (decision.allowsWork(duty, namespace, permission)) return;
            if (!reader.platformCapabilityReady(duty, namespace, permission, decision))
                throw RbacProblems.problem(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                        "authorization-capability-not-ready");
            throw ContractProblemException.forbidden("无权限访问");
        };
        if (lease == null) check.accept(reader.read(user)); else lease.require(user, check);
    }

    public void requireActivityUpload(long actor) {
        java.util.function.Consumer<Decision> check = decision -> {
            if (!allowsActivityUpload(decision)) throw ContractProblemException.forbidden("无权限访问");
        };
        if (lease==null) check.accept(current(actor)); else lease.require(actor,check);
    }

    public boolean allowsActivityUpload(Decision decision) {
        if (decision.allowsAll("ACTIVITY","activity:edit","media:write")) return true;
        return decision.accountEligible() && decision.source()==Source.ASSIGNMENT && decision.grants().stream().anyMatch(g ->
                g.businessTarget()!=null && "ORGANIZATION".equals(g.businessTarget().type()) &&
                ("ACTIVITY_ORGANIZATION_MANAGE".equals(g.dutyCode()) && g.allows("activity:organization-manage","ACTIVITY")
                || "VOLUNTEER_COORDINATE".equals(g.dutyCode()) && g.allows("points:volunteer-coordinate","POINTS")
                || "PRACTICE_COORDINATE".equals(g.dutyCode()) && g.allows("points:practice-coordinate","POINTS")));
    }

    public void requireOrganizationWork(long actor, String organization, String duty, String namespace, String permission) {
        java.util.function.Consumer<Decision> check = decision -> {
            if (decision.accountEligible() && decision.source() == cn.jualn.miniapp.module.authorization.model.RbacModels.Source.ASSIGNMENT
                    && (decision.managementOwner(namespace,permission) != null || decision.grants().stream().anyMatch(grant ->
                    duty.equals(grant.dutyCode()) && grant.allows(permission,namespace) && grant.businessTarget() != null
                    && "ORGANIZATION".equals(grant.businessTarget().type())
                    && organization.equals(grant.businessTarget().organizationId())))) return;
            throw ContractProblemException.forbidden("无权限访问");
        };
        if (lease == null) check.accept(reader.read(actor)); else lease.require(actor,check);
    }

    public Map<Long, Decision> selectedManagementDirectory(List<Long> users) {
        return reader.selectedManagementDirectory(users);
    }

    public Decision current(long user) {
        return reader.read(user);
    }

    public void requireActivityRegistrationRead(long user) {
        java.util.function.Consumer<Decision> check = decision -> {
            String permission = "activity:registration:read";
            String namespace = "ACTIVITY";
            if (!decision.allowsWork("ACTIVITY_REGISTRATION_READ", namespace, permission)
                    && !decision.allowsWork("ACTIVITY_REGISTRATION_EXPORT", namespace, permission)
                    && !decision.allowsWork("ACTIVITY_REGISTRATION_DISPOSE", namespace, permission)) {
                throw ContractProblemException.forbidden("无权限访问");
            }
        };
        if (lease == null) check.accept(reader.read(user)); else lease.require(user, check);
    }

    public void require(long user, String namespace, String... permissions) {
        if (lease == null) check(reader.read(user), namespace, permissions);
        else lease.require(user, d -> check(d, namespace, permissions));
    }

    private void check(Decision decision, String namespace, String[] permissions) {
        // Article operations use ArticleAuthorization; generic content/review/disposal entry points stay closed.
        if (decision.source() == Source.ASSIGNMENT && "ARTICLE".equals(namespace))
            throw ContractProblemException.forbidden("无权限访问");
        boolean allowed = decision.accountEligible() && decision.source() == Source.ASSIGNMENT
                && decision.allowsAll(namespace, permissions);
        if (!allowed) throw ContractProblemException.forbidden("无权限访问");
    }

    /**
     * Sa candidates are exact Permission prefilters; resource policies remain authoritative.
     */
    public List<String> candidates(Decision d) {
        if (!d.canUseAdmin()) return List.of();
        if (d.source() != Source.ASSIGNMENT) return List.of();
        Set<String> values = new TreeSet<>();
        d.grants().forEach(g -> values.addAll(g.permissionCodes()));
        d.ownerCapabilities().stream().filter(c -> d.owns(c.rootAssignmentId())).forEach(c -> values.addAll(c.permissionCodes()));
        return List.copyOf(values);
    }

    public static String namespace(cn.jualn.miniapp.common.enums.TargetType type) {
        if (type == null) throw ContractProblemException.forbidden("无权限访问");
        return switch (type) {
            case POST -> "POST";
            case ACTIVITY -> "ACTIVITY";
            case EXAM -> "PUBLIC_EVENT";
            case OFFICIAL_CONTENT -> "OFFICIAL_CONTENT";
            case ARTICLE -> "ARTICLE";
            default -> throw ContractProblemException.forbidden("无权限访问");
        };
    }
}
