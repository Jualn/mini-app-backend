package cn.jualn.miniapp.module.points.mapper;

import java.util.List;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PointAcceptanceSettingsMapper {
    record Row(String organizationId, String organizationName, String organizationStatus,
                      String evidenceId, String evidenceOrganizationId, String verification, Boolean enabled,
                      String reason, Long recordedBy, LocalDateTime recordedAt) {}
    record Receipt(String id, long actor, String organizationId, String commandKey,
                          String expectedVersion, boolean enabled, String reason, String resultJson,
                          String evidenceId, LocalDateTime recordedAt) {}

    Row setting(String organization);
    List<Row> settings(@Param("size") int size, @Param("offset") long offset);
    long count();
    List<Row> history(@Param("organization") String organization, @Param("size") int size, @Param("offset") long offset);
    long historyCount(String organization);
    Receipt receipt(@Param("actor") long actor, @Param("organization") String organization, @Param("key") String key);
    int insertEvidence(Receipt receipt);
    int insertReceipt(Receipt receipt);
    int pointToEvidence(Receipt receipt);
}
