package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface CompetitionMapper {
    record Claim(String id, String organization, String person, String status, long version,
                 LocalDateTime submittedAt, String representation) {}
    record Record(String id, String edition, String organization, String person, LocalDate occurredOn,
                  long version, String representation) {}
    record Entry(String id, String revisionId, String claimId, String recordId, String organization, String person,
                 LocalDate occurredOn, long version, String recordJson, String decisionJson) {}

    boolean hasHistory(String org);

    String edition(String id);

    String matchingEdition(@Param("org") String org, @Param("key") String key);

    void registerEdition(@Param("id") String id, @Param("org") String org, @Param("key") String key, @Param("body") String body);

    List<String> editions(@Param("org") String org, @Param("keyword") String keyword,
                          @Param("offset") int offset, @Param("limit") int limit);

    Claim claim(@Param("id") String id, @Param("lock") boolean lock);

    List<Claim> claims(@Param("organizations") Set<String> organizations, @Param("person") String person,
                       @Param("offset") int offset, @Param("limit") int limit);

    void insertClaim(Claim claim);

    void updateClaim(Claim claim);

    Record record(@Param("id") String id, @Param("lock") boolean lock);

    Record personEdition(@Param("edition") String edition, @Param("person") String person);

    String lockEdition(String edition);

    List<Record> records(@Param("organizations") Set<String> organizations, @Param("person") String person,
                         @Param("edition") String edition, @Param("offset") int offset, @Param("limit") int limit);

    void insertRecord(Record record);

    void updateRecord(Record record);

    void decision(@Param("id") String id, @Param("version") long version, @Param("body") String body);

    boolean deltaPolicy(String id);

    record AwardEvent(String recordId, String representation) {}
    List<AwardEvent> histories(@Param("ids") List<String> ids);

    default List<String> history(String id) {
        return histories(List.of(id)).stream().map(AwardEvent::representation).toList();
    }

    void link(@Param("id") String id, @Param("plan") String plan, @Param("revision") String revision,
              @Param("record") String record, @Param("claim") String claim);

    List<Entry> entries(@Param("plan") String plan, @Param("people") Set<String> people, @Param("origin") String origin,
                        @Param("id") String id, @Param("from") LocalDate from, @Param("through") LocalDate through);

    Set<String> historicalPlans(String person);

    void notice(@Param("claim") String claim, @Param("status") String status);
}
