package cn.jualn.miniapp.module.points.mapper;

import cn.jualn.miniapp.module.points.model.application.PointsApplicationQuery;
import cn.jualn.miniapp.module.points.model.application.PointsOrganization;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy.Plan;
import cn.jualn.miniapp.module.points.entity.PointApplication;
import cn.jualn.miniapp.module.points.entity.PointLedger;
@Mapper public interface PointsR3Mapper {
    List<PointLedger> managementLedgers(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    long managementLedgerCount(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    List<PointsOrganization> managementOrganizations(@Param("p") Plan plan,@Param("view") String view,@Param("search") String search,@Param("q") PointsApplicationQuery query);
    long managementOrganizationCount(@Param("p") Plan plan,@Param("view") String view,@Param("search") String search);
    long currentOrganizationCount(@Param("p") cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy.Plan plan);
    long unresolvedApplications(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    List<String> pendingOrganizations(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    List<PointApplication> applications(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    long applicationCount(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    long unknownParticipants(@Param("p") Plan plan);
    long participantCount(@Param("p") Plan plan);
    List<ParticipantTotals> personStatistics(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    List<OrganizationTotals> currentStatistics(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
    long unresolvedLedger();
    List<AcceptanceTotals> acceptanceStatistics(@Param("p") Plan plan,@Param("q") PointsApplicationQuery query);
}
