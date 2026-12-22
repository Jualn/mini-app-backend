package cn.jualn.miniapp.module.points.mapper;

import cn.jualn.miniapp.module.points.model.acceptance.PointsQualification;
import cn.jualn.miniapp.module.points.model.application.PointsApplicationQuery;
import cn.jualn.miniapp.module.points.model.receipt.PointsReceipt;
import cn.jualn.miniapp.module.points.model.receipt.PointsRequestScope;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;


import cn.jualn.miniapp.module.points.entity.PointApplication;
import cn.jualn.miniapp.module.points.entity.PointLedger;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Append-only ledger: deliberately no update/delete API. */
@Mapper
public interface PointsMapper {
    void notificationResolution(@Param("occurrence") String occurrence,@Param("outcome") String outcome,@Param("now") LocalDateTime now);
    void ensureSubject(String personId);
    String lockSubject(String personId);
    PointApplication application(long id);
    List<PointApplication> applicationsByIds(@Param("ids") List<Long> ids);
    PointApplication lockApplication(long id);
    PointLedger ledger(long id);
    Long reversal(long originalId);
    List<PointLedger> correctionLedgers(String correctionId);
    int insertApplication(PointApplication row);
    int finishApplication(PointApplication row);
    int closeApplication(PointApplication row);
    PointsQualification qualification(String organization);
    int insertLedger(PointLedger row);
    LedgerTotals totals(String personId);
    LedgerTotals lockedTotals(String personId);
    List<PointApplication> applications(@Param("personId") String personId,@Param("q") PointsApplicationQuery query);
    long applicationCount(@Param("personId") String personId,@Param("q") PointsApplicationQuery query);
    List<PointLedger> ledgers(@Param("personId") String personId,@Param("q") PointsApplicationQuery query);
    long ledgerCount(@Param("personId") String personId,@Param("q") PointsApplicationQuery query);
    List<PointApplication> adminApplications(@Param("p") cn.jualn.miniapp.module.person.service.facts.PersonFactReaders.PointsQuery plan,@Param("q") PointsApplicationQuery query);
    long adminApplicationCount(@Param("p") cn.jualn.miniapp.module.person.service.facts.PersonFactReaders.PointsQuery plan,@Param("q") PointsApplicationQuery query);
    List<ParticipantTotals> personStatistics(@Param("p") cn.jualn.miniapp.module.person.service.facts.PersonFactReaders.PointsQuery plan,@Param("q") PointsApplicationQuery query);
    long participantCount(@Param("p") cn.jualn.miniapp.module.person.service.facts.PersonFactReaders.PointsQuery plan);
    List<OrganizationTotals> organizationStatistics(@Param("p") cn.jualn.miniapp.module.person.service.facts.PersonFactReaders.PointsQuery plan,@Param("q") PointsApplicationQuery query);
    long organizationCount(@Param("p") cn.jualn.miniapp.module.person.service.facts.PersonFactReaders.PointsQuery plan);
    PointsReceipt receipt(PointsRequestScope scope);
    int audit(PointsAuthorizationAudit audit);
    int saveReceipt(@Param("s") PointsRequestScope scope,@Param("fingerprint") String fingerprint,
            @Param("json") String json,@Param("now") LocalDateTime now);
}
