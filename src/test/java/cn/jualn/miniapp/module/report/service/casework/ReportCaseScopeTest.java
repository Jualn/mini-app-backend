package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Grant;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.report.mapper.AdminReportCaseSummaryRow;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.security.AdminContextFixture;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportCaseScopeTest {
    private final RbacAuthorizationReader reader = mock(RbacAuthorizationReader.class);
    private final CurrentAuthorization auth = new CurrentAuthorization(reader);
    private final ReportMapper reports = mock(ReportMapper.class);
    private final GrowthRecordAccess growth = new GrowthRecordAccess(null, null, null, auth, null);
    private final ReportCaseQueries queries = new ReportCaseQueries(auth, null, growth, reports, null, null);
    private final ReportCaseQuery allGrowth = ReportCaseQuery.builder().growthType("ALL").build();

    @BeforeEach void open() { AdminContextFixture.open(9); }
    @AfterEach void close() { AdminContextFixture.close(); }

    @Test
    void globalPermissionAloneDoesNotAuthorizePlatformAndInvalidScopesDoNotGrantGrowth() {
        var organization = new Target("ORGANIZATION", null, "org-A");
        var permissions = List.of("report:read");
        when(reader.read(9)).thenReturn(decision(
                new Grant("plain", "REPORT_READ_V1", "REPORT", "GLOBAL", permissions, null),
                new Grant("wrong", "OTHER", "POST", "GLOBAL", permissions, null, "REPORT_READ", organization),
                new Grant("empty", "REPORT_READ_V1", "REPORT", "GLOBAL", permissions, null,
                        "REPORT_READ", new Target("ORGANIZATION", null, null))));
        assertEquals(403, assertThrows(ContractProblemException.class, () -> queries.pageCases(null)).getStatus().value());
        assertEquals(404, assertThrows(ContractProblemException.class, () -> queries.pageCases(allGrowth)).getStatus().value());
        verifyNoInteractions(reports);
    }

    @Test
    void databaseFailureOrIncompleteAggregateIsNotAnEmptyPageOrPlatformFallback() {
        when(reader.read(9)).thenReturn(decision(new Grant("scope", "REPORT_READ_V1", "REPORT",
                "GLOBAL", List.of("report:read"), null, "REPORT_READ", new Target("ORGANIZATION", null, "org-A"))));
        when(reports.selectGrowthCaseSummary("ALL", null, List.of("org-A")))
                .thenThrow(new DataAccessResourceFailureException("unavailable"))
                .thenReturn(new AdminReportCaseSummaryRow());
        for (int attempt = 0; attempt < 2; attempt++) {
            var problem = assertThrows(ContractProblemException.class, () -> queries.pageCases(allGrowth));
            assertEquals(503, problem.getStatus().value());
        }
        verify(reports, never()).selectAdminCaseSummary();
    }

    private Decision decision(Grant... grants) {
        return new Decision(9, Source.ASSIGNMENT, "current", "catalog", LocalDateTime.now(), true, List.of(grants));
    }
}
