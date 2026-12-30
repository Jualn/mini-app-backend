package cn.jualn.miniapp.module.person.mapper;

import cn.jualn.miniapp.module.person.api.HistoricalMemberOption;
import cn.jualn.miniapp.module.person.api.PersonBusinessScope;
import cn.jualn.miniapp.module.person.api.RegisteredMember;
import cn.jualn.miniapp.module.person.entity.ManagedPersonRows;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.time.LocalDateTime;
import java.util.List;
@Mapper public interface PersonBusinessMapper {
    List<ManagedPersonRows.Binding> recipientBindings(@Param("users") List<Long> users);
    record AdmissionYear(String personId, int year) {}
    List<AdmissionYear> admissionYears(@Param("persons") List<String> persons);
    record BusinessCandidateFact(String personId, String displayName, Integer admissionYear, String majorClass,
                                 String cohortId, Integer cohortNumber, String cohortStage) {}
    List<BusinessCandidateFact> businessCandidateFacts(@Param("persons") List<String> persons,
                                                       @Param("organization") String organization,
                                                       @Param("at") LocalDateTime at,
                                                       @Param("today") java.time.LocalDate today);
    List<ManagedPersonRows.Binding> personBindings(@Param("persons") List<String> persons);
    List<PersonRows.LocalMembership> candidateLocalFacts(@Param("persons") List<String> persons,
                                                       @Param("organizations") List<String> organizations);
    List<ManagedPersonRows.Profile> recipientProfiles(@Param("persons") List<String> persons);
    List<PersonRows.Head> recipientHeads(@Param("persons") List<String> persons);
    List<PersonRows.LocalMembership> recipientLocalFacts(@Param("persons") List<String> persons,
                                                       @Param("organization") String organization);
    List<PersonRows.Membership> candidateMemberships(@Param("persons") List<String> persons);
    List<PersonRows.Membership> recipientMemberships(@Param("persons") List<String> persons,
                                                   @Param("organization") String organization);

    cn.jualn.miniapp.module.person.entity.PersonRows.RosterCompleteness completeness(String organization);
    int saveCompleteness(cn.jualn.miniapp.module.person.entity.PersonRows.RosterCompleteness row);
    List<String> rosterDependencies(@Param("organization") String organization,@Param("at") LocalDateTime at);
    List<cn.jualn.miniapp.module.person.entity.PersonRows.Event> rosterHistory(@Param("organization") String organization,@Param("limit") int limit,@Param("offset") long offset);
    long rosterHistoryCount(String organization);
    long mentorExists(String person);
    List<String> activeOrganizations();
    List<String> allOrganizations();
    List<RegisteredMember> currentMembers(@Param("organization") String organization,@Param("at") LocalDateTime at);
    List<RegisteredMember> currentMemberWindow(@Param("organization") String organization,
                                               @Param("at") LocalDateTime at, @Param("after") String after,
                                               @Param("persons") List<String> persons, @Param("limit") int limit);
    List<String> historicalMembers(@Param("organization") String organization, @Param("from") LocalDateTime from,
                                   @Param("until") LocalDateTime until);
    List<HistoricalMemberOption> importMembers(@Param("organization") String organization,
            @Param("from") LocalDateTime from, @Param("until") LocalDateTime until);
    List<HistoricalMemberOption> registeredMemberOptions(@Param("organization") String organization,
            @Param("at") LocalDateTime at, @Param("keyword") String keyword,
            @Param("offset") int offset, @Param("limit") int limit);
    List<HistoricalMemberOption> registeredMemberHints(@Param("organization") String organization,
            @Param("at") LocalDateTime at,@Param("persons") List<String> persons);
    List<HistoricalMemberOption> historicalMemberOptions(
            @Param("organization") String organization, @Param("from") LocalDateTime from,
            @Param("until") LocalDateTime until, @Param("excludeUser") long excludeUser,
            @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);
    List<String> serviceImportPeopleByNameAndClass(@Param("name") String name, @Param("majorClass") String majorClass);
    PersonBusinessScope scope(String id);
    PersonBusinessScope assignmentScope(String id);
    List<PersonBusinessScope> forUser(long user);
    List<PersonBusinessScope> forAuthority(String authority);
    int insertScope(PersonBusinessScope scope);
    int revokeScope(@Param("id") String id,@Param("actor") long actor,@Param("reason") String reason,@Param("now") LocalDateTime now);
}
