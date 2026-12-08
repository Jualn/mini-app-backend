package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.authorization.service.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.TransactionalAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.denied;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.missing;

@Service
@RequiredArgsConstructor
class ServiceHoursAuthorization {
    enum Duty {
        SERVICE_ITEM_MANAGE("points:service-item-manage"),
        SERVICE_ROSTER_MANAGE("points:service-roster-manage"),
        SERVICE_HOURS_RECOGNIZE("points:service-hours-recognize"),
        SERVICE_RECORD_CORRECT("points:service-record-correct"),
        SERVICE_PROPOSAL_REVIEW("points:service-proposal-review"),
        SERVICE_RECORD_IMPORT("points:service-record-import"),
        POINTS_HOURS_REPORT("points:report"),
        POINTS_PERSON_HISTORY_REPORT("points:person-history-report"),
        POINTS_POLICY_MANAGE("points:policy-manage"),
        POINTS_CLASSIFICATION_REVIEW("points:classify"),
        POINTS_COMPETITION_REVIEW("points:competition-review");

        final String permission;
        Duty(String permission) { this.permission = permission; }
    }

    record Scope(boolean platform, Set<String> organizations) {
        Scope {
            organizations = Set.copyOf(organizations);
        }

        Set<String> filter(String organization) {
            if (organization == null) return platform ? null : organizations;
            require(organization);
            return Set.of(organization);
        }

        boolean includes(String organization) {
            return platform || organizations.contains(organization);
        }

        boolean isEmpty() {
            return !platform && organizations.isEmpty();
        }

        Scope union(Scope other) {
            if (platform || other.platform) return new Scope(true, Set.of());
            var combined = new HashSet<>(organizations);
            combined.addAll(other.organizations);
            return new Scope(false, combined);
        }

        void require(String organization) {
            if (!includes(organization)) throw missing();
        }
    }

    private final CurrentAuthorization current;
    private final TransactionalAuthorization transactions;
    private final PersonBusinessScopes people;

    Scope read(long actor, Duty... duties) {
        return scope(decision(actor), duties);
    }

    Decision decision(long actor) {
        return current.current(actor);
    }

    Decision begin(long actor) {
        transactions.begin(PersonAuthorityGate.Access.SHARED, actor);
        return transactions.currentNow(actor);
    }

    void requireWrite(Decision decision, String organization, Duty... duties) {
        scope(decision, duties).require(organization);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                scope(transactions.currentNow(decision.userId()), duties).require(organization);
            }
        });
    }

    Scope scope(Decision decision, Duty... duties) {
        var scope = availableScope(decision, duties);
        if (scope.isEmpty()) throw denied();
        return scope;
    }

    Scope availableScope(Decision decision, Duty... duties) {
        if (!decision.accountEligible() || decision.source() != Source.ASSIGNMENT) throw denied();
        if (Arrays.stream(duties).anyMatch(duty -> decision.allowsWork(duty.name(), "POINTS", duty.permission))) {
            return new Scope(true, Set.of());
        }
        var organizations = new HashSet<String>();
        for (var grant : decision.grants()) {
            var target = grant.businessTarget();
            if (target == null || !"ORGANIZATION".equals(target.type())) continue;
            for (var duty : duties) {
                if (duty != Duty.POINTS_PERSON_HISTORY_REPORT && duty.name().equals(grant.dutyCode())
                        && grant.allows(duty.permission, "POINTS")) organizations.add(target.organizationId());
            }
        }
        return new Scope(false, organizations);
    }

    String self(long user) {
        people.lock(false);
        String person = people.trustedBoundPerson(user);
        if (person == null) throw denied();
        return person;
    }

    void independentActor(long user, String person) {
        if (people.historicallyBound(person, user)) throw cn.jualn.miniapp.module.points.PointsProblems.forbidden("self-review-forbidden");
    }
}
