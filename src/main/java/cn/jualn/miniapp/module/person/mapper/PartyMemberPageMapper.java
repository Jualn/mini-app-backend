package cn.jualn.miniapp.module.person.mapper;

import cn.jualn.miniapp.module.person.entity.ManagedPersonRows.Identifier;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Projections for an already authorized, paginated organization member result, not a people search. */
@Mapper
public interface PartyMemberPageMapper {
    record Facts(String personId, String profileStatus, String majorClass, Integer admissionYear,
                 boolean everBoundToActor, boolean currentlyBound, String experienceStage, LocalDate effectiveOn,
                 String cohortId, String cohortStage, Integer cohortNumber, LocalDate cohortStartsOn, boolean initialStageUnrecorded) {}

    List<Facts> facts(@Param("ids") List<String> pageIds, @Param("actor") long actor,
                      @Param("organization") String organization);

    List<Identifier> activeRosterIdentifiers(@Param("ids") List<String> pageIds,
                                             @Param("namespace") String namespace);
}
