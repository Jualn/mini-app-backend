package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.article.api.ArticleReferenceReadService;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskClosure;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LearningTaskConfigurationQueries {
    private final LearningTaskQueries tasks;
    private final LearningTaskAuthorizationPolicy authorization;
    private final LearningTaskScopePolicy scopes;
    private final LearningTaskLedgerMapper ledger;
    private final ArticleReferenceReadService articles;
    private final Clock clock;
    private final LearningCreditAccounting credits;

    public LearningTaskConfigurationQueries(LearningTaskQueries tasks,
                                            LearningTaskAuthorizationPolicy authorization,
                                            LearningTaskScopePolicy scopes,
                                            LearningTaskLedgerMapper ledger,
                                            ArticleReferenceReadService articles,
                                            LearningCreditAccounting credits,
                                            @Qualifier("applicationClock") Clock clock) {
        this.tasks = tasks;
        this.authorization = authorization;
        this.scopes = scopes;
        this.ledger = ledger;
        this.articles = articles;
        this.credits = credits;
        this.clock = clock;
    }

    public record Organization(String organizationId, String displayName) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Closure(boolean allowed, String reason, String recheckAt) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditReward(String planId, String revisionId, String project, String planName,
                               String ruleName, String points, String deadlinePolicy) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Summary(String evaluatedAt, String responsibleLabel, String articleTitle,
                          List<Organization> organizations, Closure closure, CreditReward creditReward) {}

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Summary get(long id) {
        long actor = authorization.authorize(TaskAction.READ, id, null);
        var task = tasks.get(id);
        var now = LocalDateTime.ofInstant(clock.instant(), TimeConfig.BUSINESS_ZONE);
        String responsible = null;
        if (task.managementTarget() != null) responsible = "PLATFORM".equals(task.managementTarget().type()) ? "平台"
                : scopes.configurationOrganizationName(actor, id, task.managementTarget().organizationId());
        var names = new ArrayList<Organization>();
        if (task.audience() != null) {
            var ids = new LinkedHashSet<String>();
            for (var group : task.audience().organizationSelections()) ids.add(group.organizationId());
            for (String organization : ids) {
                String name = scopes.configurationOrganizationName(actor, id, organization);
                if (name != null) names.add(new Organization(organization, name));
            }
        }
        String title = null;
        if (task.articleId() != null && "AVAILABLE".equals(task.articleAvailability())) {
            try { title = articles.publicTitle(task.articleId()); }
            catch (ContractProblemException unavailable) {
                if (unavailable.getStatus().value() != 404 && unavailable.getStatus().value() != 503) throw unavailable;
            } catch (DataAccessException unavailable) { /* Optional display, never an authorization fallback. */ }
        }
        var closure = LearningTaskClosure.evaluate(task.status().name(), task.firstDeadline(),
                "PUBLISHED".equals(task.status().name()) ? ledger.assignments(id) : List.of(), now);
        CreditReward reward = null;
        if (task.credit() != null) {
            var credit = task.credit();
            var facts = credits.rewardSummary(credit.planId(), credit.revisionId(), credit.project());
            if (facts != null && scopes.configurationOrganizationReadable(actor, id, facts.organizationId())) {
                reward = new CreditReward(credit.planId(), credit.revisionId(),
                        credit.project() == null ? "LEARNING_TASK" : credit.project(), facts.planName(),
                        facts.ruleName(), facts.points(), facts.deadlinePolicy());
            }
        }
        scopes.finish(actor, false);
        return new Summary(wire(now), responsible, title, List.copyOf(names),
                new Closure(closure.allowed(), closure.reason(), closure.recheckAt() == null ? null : wire(closure.recheckAt())), reward);
    }

    private String wire(LocalDateTime time) { return time.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME); }
}
