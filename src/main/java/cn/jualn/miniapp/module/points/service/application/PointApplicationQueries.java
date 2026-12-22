package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.points.mapper.LedgerTotals;
import cn.jualn.miniapp.module.points.model.ApplicationPage;
import cn.jualn.miniapp.module.points.model.acceptance.AcceptingOrganizations;
import cn.jualn.miniapp.module.points.model.acceptance.PointsEligibility;
import cn.jualn.miniapp.module.points.model.application.ApplicationAction;
import cn.jualn.miniapp.module.points.model.application.ManagedLedgerEntry;
import cn.jualn.miniapp.module.points.model.application.PointApplicationDetail;
import cn.jualn.miniapp.module.points.model.application.PointsApplicationQuery;
import cn.jualn.miniapp.module.points.model.application.PointsOrganization;
import cn.jualn.miniapp.module.points.model.ledger.LedgerBalance;
import cn.jualn.miniapp.module.points.model.ledger.LedgerCorrection;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntry;
import cn.jualn.miniapp.module.points.model.statistics.AcceptanceStatistics;
import cn.jualn.miniapp.module.points.model.statistics.OrganizationStatistics;
import cn.jualn.miniapp.module.points.model.statistics.PersonStatistics;
import cn.jualn.miniapp.module.points.model.statistics.StatisticsPage;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.points.model.PointsProblems.Dependency;
import cn.jualn.miniapp.module.points.entity.PointApplication;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;
import cn.jualn.miniapp.module.points.mapper.PointsR3Mapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import cn.jualn.miniapp.module.points.entity.PointLedger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.points.model.PointsProblems.conflict;
import static cn.jualn.miniapp.module.points.model.PointsProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;
import static cn.jualn.miniapp.module.points.model.PointsProblems.unavailable;

import static cn.jualn.miniapp.module.points.service.application.PointApplicationTransactions.outsideTransaction;
import static cn.jualn.miniapp.module.points.service.application.PointApplicationTransactions.repeatableRead;
import static cn.jualn.miniapp.module.points.service.application.PointsService.validate;

@Service
public class PointApplicationQueries {
    private final PointsMapper db;
    private final PointsR3Mapper queries;
    private final PointApplicationAccess access;
    private final Clock clock;
    private final PointApplicationRecords records;
    private final TransactionTemplate transaction;

    public PointApplicationQueries(PointsMapper db, PointsR3Mapper queries, PointApplicationAccess access,
                                   Clock clock, PlatformTransactionManager manager) {
        this.db = db;
        this.queries = queries;
        this.access = access;
        this.clock = clock;
        this.records = new PointApplicationRecords(db, access);
        this.transaction = repeatableRead(manager);
    }

    public PointsEligibility eligibility() {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.ELIGIBILITY);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.ELIGIBILITY, actor);
            return access.eligibility(actor, access.evaluatedAt(now()));
        });
    }

    public AcceptingOrganizations acceptingOrganizations() {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.ELIGIBILITY);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.ELIGIBILITY, actor);
            return access.acceptingOrganizations(actor);
        });
    }

    public LedgerCorrection correction(String correctionId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.READ, actor);
            var rows = db.correctionLedgers(correctionId);
            if (rows.isEmpty()) throw missing();
            if (rows.size() != 2) throw unavailable(Dependency.AUTHORIZATION);
            var r = rows.stream().filter(l -> "REVERSAL".equals(l.getKind())).findFirst().orElseThrow(() -> unavailable(Dependency.AUTHORIZATION));
            var g = rows.stream().filter(l -> "CORRECTION_GRANT".equals(l.getKind())).findFirst().orElseThrow(() -> unavailable(Dependency.AUTHORIZATION));
            if (!java.util.Objects.equals(r.getApplicationId(), g.getApplicationId()) || !java.util.Objects.equals(r.getPersonId(), g.getPersonId())
                    || !java.util.Objects.equals(r.getOriginalLedgerId(), g.getOriginalLedgerId()) || !java.util.Objects.equals(r.getOperatorUserId(), g.getOperatorUserId())
                    || !java.util.Objects.equals(r.getSubmittedBindingId(), g.getSubmittedBindingId()) || !java.util.Objects.equals(r.getAcceptingOrganizationId(), g.getAcceptingOrganizationId())
                    || !java.util.Objects.equals(r.getMembershipId(), g.getMembershipId()) || !java.util.Objects.equals(r.getApplicantUserId(), g.getApplicantUserId())
                    || !java.util.Objects.equals(r.getReason(), g.getReason()) || !java.util.Objects.equals(r.getBasis(), g.getBasis()) || !java.util.Objects.equals(r.getCreatedAt(), g.getCreatedAt()))
                throw unavailable(Dependency.AUTHORIZATION);
            access.requireApplication(actor, records.application(records.requiredApplication(r.getApplicationId())), ApplicationAction.READ);
            return new LedgerCorrection(correctionId, r.getApplicationId(), r.getPersonId(), r.getOriginalLedgerId(), r.getOperatorUserId(), r.getReason(), r.getBasis(), r.getCreatedAt(), records.ledger(r), records.ledger(g));
        });
    }

    public ApplicationPage<LedgerEntry> applicationLedger(long applicationId, PointsApplicationQuery q) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        validate(q);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.READ, actor);
            var app = records.requiredApplication(applicationId);
            access.requireApplication(actor, records.application(app), ApplicationAction.READ);
            var filter = new PointsApplicationQuery(q.page(), q.pageSize(), null, q.kind(), applicationId);
            return new ApplicationPage<>(db.ledgers(app.getPersonId(), filter).stream().map(records::ledger).toList(), q.page(), q.pageSize(), checkedCount(db.ledgerCount(app.getPersonId(), filter)));
        });
    }

    public PointApplicationDetail mine(long applicationId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.MY_READ);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.MY_READ, actor);
            var row = records.requiredApplication(applicationId);
            records.requireOwn(actor, records.application(row));
            return records.application(row);
        });
    }

    public PointApplicationDetail adminApplication(long applicationId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.READ, actor);
            var row = records.requiredApplication(applicationId);
            access.requireApplication(actor, records.application(row), ApplicationAction.READ);
            return managed(actor, row);
        });
    }

    public LedgerEntry adminLedger(long ledgerId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.READ, actor);
            var row = db.ledger(ledgerId);
            if (row == null) throw missing();
            access.requireApplication(actor, records.application(records.requiredApplication(row.getApplicationId())), ApplicationAction.READ);
            return records.ledger(row);
        });
    }

    public LedgerBalance summary() {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.MY_READ);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.MY_READ, actor);
            var person = records.ownSubject(actor).personId();
            return PointsAmounts.summary(person, db.totals(person), access.evaluatedAt(now()));
        });
    }

    public ApplicationPage<PointApplicationDetail> applications(PointsApplicationQuery q) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.MY_READ);
        validate(q);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.MY_READ, actor);
            var person = records.ownSubject(actor).personId();
            long count = checkedCount(db.applicationCount(person, q));
            return new ApplicationPage<>(db.applications(person, q).stream().map(records::application).toList(), q.page(), q.pageSize(), count);
        });
    }

    public ApplicationPage<LedgerEntry> ledgers(PointsApplicationQuery q) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.MY_READ);
        validate(q);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.MY_READ, actor);
            var application = q.applicationId() == null ? null : records.application(records.requiredApplication(q.applicationId()));
            var person = records.ownSubject(actor).personId();
            if (application != null && !person.equals(application.personId())) throw missing();
            long count = checkedCount(db.ledgerCount(person, q));
            return new ApplicationPage<>(db.ledgers(person, q).stream().map(records::ledger).toList(), q.page(), q.pageSize(), count);
        });
    }

    public ApplicationPage<PointApplicationDetail> adminApplications(PointsApplicationQuery q, String personId, String organizationId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        validate(q);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.READ, actor);
            var plan = access.applicationPlan(actor, personId, organizationId, q);
            long count = checkedCount(queries.applicationCount(plan, q));
            return new ApplicationPage<>(queries.applications(plan, q).stream().map(row -> managed(actor, row)).toList(), q.page(), q.pageSize(), count);
        });
    }

    private PointApplicationDetail managed(long actor, PointApplication row) {
        var result = records.application(row);
        access.requireApplication(actor, result, ApplicationAction.READ);
        return result.managed(access.management(actor, result));
    }

    public ApplicationPage<ManagedLedgerEntry> managementLedgers(PointsApplicationQuery q, String personId, String organizationId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        validate(q);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.READ, actor);
            var plan = access.applicationPlan(actor, personId, organizationId, q);
            long count = checkedCount(queries.managementLedgerCount(plan, q));
            var ledgerPage = queries.managementLedgers(plan, q);
            if (ledgerPage.isEmpty()) return new ApplicationPage<>(List.of(), q.page(), q.pageSize(), count);
            var ids = ledgerPage.stream().map(PointLedger::getApplicationId).filter(Objects::nonNull).distinct().toList();
            var applications = (ids.isEmpty() ? List.<PointApplication>of() : db.applicationsByIds(ids)).stream()
                    .collect(Collectors.toMap(PointApplication::getId, Function.identity()));
            var rows = ledgerPage.stream().map(row -> {
                var app = applications.get(row.getApplicationId());
                if (app == null) throw missing();
                if (!Objects.equals(row.getPersonId(), app.getPersonId())
                        || !Objects.equals(row.getAcceptingOrganizationId(), app.getAcceptingOrganizationId())
                        || !Objects.equals(row.getMembershipId(), app.getMembershipId())) throw unavailable(Dependency.AUTHORIZATION);
                var detail = managed(actor, app);
                return new ManagedLedgerEntry(records.ledger(row), detail);
            }).toList();
            return new ApplicationPage<>(rows, q.page(), q.pageSize(), count);
        });
    }

    public ApplicationPage<PointsOrganization> managementOrganizations(String view, String search, PointsApplicationQuery q) {
        outsideTransaction();
        if (!java.util.Set.of("APPLICATIONS", "LEDGER", "CURRENT", "ACCEPTING").contains(view)) throw invalid("view");
        if (search != null && search.codePointCount(0, search.length()) > 100) throw invalid("q");
        long actor = access.actor(ApplicationAction.READ);
        validate(q);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.READ, actor);
            var plan = java.util.Set.of("CURRENT", "ACCEPTING").contains(view)
                    ? access.organizationPlan(actor, view) : access.applicationPlan(actor, null, null, q);
            String value = search == null || search.isBlank() ? null : search.trim();
            return new ApplicationPage<>(queries.managementOrganizations(plan, view, value, q), q.page(), q.pageSize(),
                    checkedCount(queries.managementOrganizationCount(plan, view, value)));
        });
    }

    public StatisticsPage<PersonStatistics> personStatistics(PointsApplicationQuery q, String personId, String organizationId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        validate(q);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.READ, actor);
            var plan = access.personPlan(actor, personId, organizationId);
            long count = checkedCount(queries.participantCount(plan));
            var items = queries.personStatistics(plan, q).stream().map(row -> {
                var totals = PointsAmounts.summary(row.personId(), new LedgerTotals(row.granted(), row.reversed()), plan.now());
                return new PersonStatistics(row.personId(), totals.balance(), totals.totalGranted(), totals.totalReversed(),
                        checkedCount(row.applicationCount()), checkedCount(row.pendingCount()), checkedCount(row.approvedCount()), checkedCount(row.rejectedCount()), checkedCount(row.closedCount()), row.personName());
            }).toList();
            return new StatisticsPage<>(items, q.page(), q.pageSize(), count, "CURRENT", plan.now());
        });
    }

    public StatisticsPage<OrganizationStatistics> organizationStatistics(PointsApplicationQuery q, String organizationId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        validate(q);
        return transaction.execute(transactionStatus -> {
            access.begin(ApplicationAction.READ, actor);
            var plan = access.statisticsPlan(actor, organizationId, false);
            long count = checkedCount(queries.currentOrganizationCount(plan));
            var items = queries.currentStatistics(plan, q).stream().map(row -> {
                var totals = PointsAmounts.summary(null, new LedgerTotals(row.granted(), row.reversed()), plan.now());
                return new OrganizationStatistics(row.organizationId(), checkedCount(row.participantCount()), totals.balance(), totals.totalGranted(), totals.totalReversed(), access.organizationName(row.organizationId()));
            }).toList();
            return new StatisticsPage<>(items, q.page(), q.pageSize(), count, "CURRENT", plan.now());
        });
    }

    public StatisticsPage<AcceptanceStatistics> acceptanceStatistics(PointsApplicationQuery q, String organizationId) {
        outsideTransaction();
        long actor = access.actor(ApplicationAction.READ);
        validate(q);
        return transaction.execute(status -> {
            access.begin(ApplicationAction.READ, actor);
            var plan = access.statisticsPlan(actor, organizationId, true);
            var items = queries.acceptanceStatistics(plan, q).stream().map(row -> {
                var totals = PointsAmounts.summary(null, new LedgerTotals(row.granted(), row.reversed()), plan.now());
                return new AcceptanceStatistics(row.organizationId(), checkedCount(row.applicationCount()), totals.balance(), totals.totalGranted(), totals.totalReversed(), access.organizationName(row.organizationId()));
            }).toList();
            return new StatisticsPage<>(items, q.page(), q.pageSize(), checkedCount(plan.organizations().size()), "ACCEPTING_ORGANIZATION", plan.now());
        });
    }

    private LocalDateTime now() {
        return PlatformTime.utcNow(clock).truncatedTo(ChronoUnit.MICROS);
    }

    private long checkedCount(long count) {
        if (count < 0 || count > PointsAmounts.MAX) throw conflict("overflow");
        return count;
    }
}
