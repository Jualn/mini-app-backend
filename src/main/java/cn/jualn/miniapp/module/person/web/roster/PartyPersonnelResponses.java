package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.PersonnelAccounts;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels;
import cn.jualn.miniapp.module.person.model.roster.PartyPersonnelEffect;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Only facts the use case chose to disclose. In particular, absent history is not an empty history. */
public final class PartyPersonnelResponses {
    private PartyPersonnelResponses() {}

    public record MemberFilterOptions(List<Integer> admissionYears) {}

    public record Organization(String organizationId, String name, String type, List<String> allowedOperations) {
        static Organization from(PartyPersonnelDirectory.Organization value) {
            return new Organization(value.organizationId(), value.name(), value.type(), value.allowedOperations());
        }
    }

    public record OrganizationPage(List<Organization> items, int page, int pageSize, long totalItems,
                                   long authorizedOrganizationCount, Instant evaluatedAt) {
        static OrganizationPage from(PartyPersonnelDirectory.OrganizationPage value) {
            return new OrganizationPage(value.items().stream().map(Organization::from).toList(),
                    value.page(), value.pageSize(), value.totalItems(), value.authorizedOrganizationCount(), value.evaluatedAt());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StageExperience(String experienceId, String stageId, PartyCohortResponse cohort,
                                  LocalDate effectiveOn, LocalDate endedBefore) {
        static StageExperience from(PartyPersonnelDirectory.StageExperience value) {
            return new StageExperience(value.experienceId(), value.stageId(), PartyCohortResponse.from(value.cohort()),
                    value.effectiveOn(), value.endedBefore());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Member(String personId, String membershipId, String organizationId, String realName,
                         String studentNumberMasked, String studentNumber, String majorClass, String stageId,
                         Integer admissionYear, PartyCohortResponse cohort, LocalDate stageEffectiveOn,
                         List<StageExperience> stageHistory, List<String> editableFields, boolean canRemove,
                         boolean canAddAffiliation, List<String> allowedOperations) {
        static Member from(PartyPersonnelDirectory.Member value) {
            return new Member(value.personId(), value.membershipId(), value.organizationId(), value.realName(),
                    value.studentNumberMasked(), value.studentNumber(), value.majorClass(), value.stageId(),
                    value.admissionYear(), PartyCohortResponse.from(value.cohort()), value.stageEffectiveOn(),
                    map(value.stageHistory(), StageExperience::from), value.editableFields(), value.canRemove(),
                    value.canAddAffiliation(), value.allowedOperations());
        }
    }

    public record MemberPage(List<Member> items, int page, int pageSize, long totalItems, Instant evaluatedAt) {
        static MemberPage from(PartyPersonnelDirectory.MemberPage value) {
            return new MemberPage(value.items().stream().map(Member::from).toList(),
                    value.page(), value.pageSize(), value.totalItems(), value.evaluatedAt());
        }
    }

    public record AccountOption(String userId, String nickname, boolean available) {}
    public record AccountPage(List<AccountOption> items, int page, int pageSize, long totalItems, Instant evaluatedAt) {
        static AccountPage from(PersonnelQueryModels.Page<PersonnelAccounts.AccountOption> value) {
            return new AccountPage(value.items().stream()
                    .map(item -> new AccountOption(item.userId(), item.nickname(), item.available())).toList(),
                    value.page(), value.pageSize(), value.totalItems(), value.evaluatedAt());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Binding(String personId, String userId, String nickname, String bindingId, String version, Instant evaluatedAt) {
        static Binding from(PersonnelAccounts.BindingView value) {
            return new Binding(value.personId(), value.userId(), value.nickname(), value.bindingId(),
                    value.version(), value.evaluatedAt());
        }
    }

    public record Candidate(String personId, String realName) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Match(String outcome, String matchToken, String issue, String membershipAction,
                        List<Candidate> candidates, Map<String, Object> current) {
        static Match from(PartyPersonnelPlans.Match value) {
            return new Match(value.outcome(), value.matchToken(), value.issue(), value.membershipAction(),
                    map(value.candidates(), c -> new Candidate(c.personId(), c.realName())), value.current());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Effect(int sequence, String organizationId, String targetOrganizationId, String displayName,
                         List<String> actions, List<String> correctedFields, Map<String, Object> changes) {
        static Effect from(PartyPersonnelEffect value) {
            return new Effect(value.sequence(), value.organizationId(), value.targetOrganizationId(), value.displayName(),
                    value.actions(), value.correctedFields(), value.evidenceChanges());
        }
    }

    public record Totals(long created, long reused, long corrected, long joined, long removed, long unchanged, long skipped) {
        static Totals from(PartyPersonnelPlans.Totals value) {
            return new Totals(value.created(), value.reused(), value.corrected(), value.joined(), value.removed(),
                    value.unchanged(), value.skipped());
        }
    }

    public record Plan(String planId, Instant expiresAt, Totals totals, List<Effect> effects, String planToken) {
        static Plan from(PartyPersonnelPlans.Plan value) {
            return new Plan(value.planId(), value.expiresAt(), Totals.from(value.totals()),
                    value.effects().stream().map(Effect::from).toList(), value.planToken());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Receipt(String planId, Instant committedAt, Totals totals, List<String> affectedOrganizationIds,
                          String importId) {
        static Receipt from(PartyPersonnelPlans.Receipt value) {
            return new Receipt(value.planId(), value.committedAt(), Totals.from(value.totals()),
                    value.affectedOrganizationIds(), value.importId());
        }
    }

    private static <T, R> List<R> map(List<T> values, Function<T, R> convert) {
        return values == null ? null : values.stream().map(convert).toList();
    }
}
