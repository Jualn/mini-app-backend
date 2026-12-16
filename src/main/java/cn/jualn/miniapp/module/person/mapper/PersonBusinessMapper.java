package cn.jualn.miniapp.module.person.mapper;

import cn.jualn.miniapp.module.person.entity.ManagedPersonRows;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.time.LocalDateTime;
import java.util.List;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.HistoricalMemberOption;
@Mapper public interface PersonBusinessMapper {
    List<ManagedPersonRows.Binding> recipientBindings(@Param("users") List<Long> users);
    List<ManagedPersonRows.Profile> recipientProfiles(@Param("persons") List<String> persons);
    List<PersonRows.Head> recipientHeads(@Param("persons") List<String> persons);
    List<PersonRows.LocalMembership> recipientLocalFacts(@Param("persons") List<String> persons,
                                                       @Param("organization") String organization);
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
    cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Roster roster(String organization);
    List<cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.MemberRef> currentMembers(@Param("organization") String organization,@Param("at") LocalDateTime at);
    List<String> historicalMembers(@Param("organization") String organization, @Param("from") LocalDateTime from,
                                   @Param("until") LocalDateTime until);
    List<HistoricalMemberOption> historicalMemberOptions(
            @Param("organization") String organization, @Param("from") LocalDateTime from,
            @Param("until") LocalDateTime until, @Param("excludeUser") long excludeUser,
            @Param("keyword") String keyword, @Param("offset") int offset, @Param("limit") int limit);
    List<String> serviceImportPeopleByNameAndClass(@Param("name") String name, @Param("majorClass") String majorClass);
    Scope scope(String id);
    Scope assignmentScope(String id);
    List<Scope> forUser(long user);
    List<Scope> forAuthority(String authority);
    int insertScope(Scope scope);
    int revokeScope(@Param("id") String id,@Param("actor") long actor,@Param("reason") String reason,@Param("now") LocalDateTime now);
}
