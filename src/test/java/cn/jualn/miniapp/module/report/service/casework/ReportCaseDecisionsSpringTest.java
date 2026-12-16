package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetail;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.governance.ContentModeration;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetails;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.report.api.ReportTargetAuthorization;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.report.entity.Report;
import cn.jualn.miniapp.module.report.entity.ReportResolution;
import cn.jualn.miniapp.module.report.model.ReportStatus;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.module.report.mapper.ReportResolutionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real Spring interception and transaction manager; connection and collaborators are test doubles. */
class ReportCaseDecisionsSpringTest {
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @Import({ReportCaseDecisions.class, ReportResolutionFacts.class})
    static class Config {
        @Bean DataSource source() throws Exception {
            var source = mock(DataSource.class);
            var connection = mock(Connection.class);
            when(connection.getAutoCommit()).thenReturn(true);
            when(source.getConnection()).thenReturn(connection);
            return source;
        }
        @Bean DataSourceTransactionManager transactions(DataSource source) {
            return new DataSourceTransactionManager(source);
        }
        @Bean CurrentAuthorization permissions() { return mock(CurrentAuthorization.class); }
        @Bean ReportTargetAuthorization target() { return mock(ReportTargetAuthorization.class); }
        @Bean GrowthManagementTargets growth() { return mock(GrowthManagementTargets.class); }
        @Bean AdminContentDetails details() { return mock(AdminContentDetails.class); }
        @Bean ContentModeration content() { return mock(ContentModeration.class); }
        @Bean AdminAuditJournal journal() { return mock(AdminAuditJournal.class); }
        @Bean ReportMapper reports() { return mock(ReportMapper.class); }
        @Bean ReportResolutionMapper resolutions() { return mock(ReportResolutionMapper.class); }
        @Bean NotifyService notifications() { return mock(NotifyService.class); }
        @Bean ObjectMapper json() { return new ObjectMapper(); }
    }

    @Test void fixedCoverageAndNotificationShareTheResolutionTransaction() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var reports = context.getBean(ReportMapper.class);
            var facts = context.getBean(ReportResolutionFacts.class);
            var resolutions = context.getBean(ReportResolutionMapper.class);
            var content = context.getBean(ContentModeration.class);
            // The use case calls the MANDATORY proxy. Verify its mock after rollback, not the proxy.
            AdminAuditJournal journal = AopTestUtils.getUltimateTargetObject(context.getBean(AdminAuditJournal.class));
            var notifications = context.getBean(NotifyService.class);
            var connection = context.getBean(DataSource.class).getConnection();
            var decision = ResolveReportCommand.builder().operatorId(7L).targetType("post").targetId(41L)
                    .decision(ReportStatus.VIOLATION_HANDLED).contentAction("TAKE_DOWN").remark("verified").build();

            assertThrows(IllegalTransactionStateException.class, () -> facts.accept(new ResolvedReportCase(
                    "post", 41L, List.of(2L), ReportStatus.VIOLATION_HANDLED,
                    ResolvedReportCase.TargetEffect.TAKEN_DOWN, 7L, "verified", null)));
            verifyNoInteractions(resolutions);
            var detail = new AdminContentDetail();
            detail.setStatus("published");
            when(context.getBean(AdminContentDetails.class).getContentDetailForReport(AdminContentType.POST, 41L)).thenReturn(detail);
            when(context.getBean(ReportTargetAuthorization.class).mayDispose("post", 41L, 7L)).thenReturn(true);
            when(reports.selectPendingReportIdsForUpdate(1, 41L)).thenReturn(List.of(2L, 5L));
            when(reports.resolvePendingCase(eq(1), eq(41L), eq(1), eq(7L), eq("verified"), any())).thenReturn(2);
            when(reports.selectById(2L)).thenReturn(Report.builder().reporterId(13L).build());
            doAnswer(i -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertEquals(Connection.TRANSACTION_READ_COMMITTED,
                        TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
                ReportResolution resolution = i.getArgument(0);
                assertEquals("[\"2\",\"5\"]", resolution.getReportIds());
                assertEquals("violation", resolution.getDecision());
                assertEquals("TAKE_DOWN", resolution.getContentAction());
                assertEquals("UPHELD_HIDDEN", resolution.getOutcome());
                resolution.setId(92L);
                return null;
            }).when(resolutions).insert(any());
            var failed = new IllegalStateException("notification failure");
            doThrow(failed).when(notifications).processNotificationPayload(any());

            assertSame(failed, assertThrows(IllegalStateException.class,
                    () -> context.getBean(ReportCaseDecisions.class).resolveCase(decision)));

            var order = inOrder(content, reports, journal, resolutions, notifications, connection);
            order.verify(content).lockReportTarget(AdminContentType.POST, 41L);
            order.verify(reports).selectPendingReportIdsForUpdate(1, 41L);
            order.verify(journal).confirmed(7L, "resolveAdminReportCase", "REPORT_CASE", "post:41");
            order.verify(content).executeReportTakeDown(any());
            order.verify(reports).resolvePendingCase(eq(1), eq(41L), eq(1), eq(7L), eq("verified"), any());
            order.verify(resolutions).outcome(List.of(2L, 5L), "UPHELD_HIDDEN");
            order.verify(resolutions).insert(any());
            order.verify(notifications).processNotificationPayload(argThat(
                    p -> "report:2:resolution:92".equals(p.getSourceKey()) && p.getReceiverId() == 13L));
            order.verify(connection).rollback();
            verify(connection, never()).commit();
            verify(content, never()).executeAction(any());
            verify(journal, never()).operation(anyString(), anyLong(), anyString(), anyString(), anyString(), any());
        }
    }

    @Test void invalidDecisionRemarksAreRejectedBeforeTargetOrReportWrites() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var service = context.getBean(ReportCaseDecisions.class);
            for (String text : List.of("😀😀😀", "    ", "  中   ", "核实情况\uDC00")) {
                var decision = ResolveReportCommand.builder().operatorId(7L).targetType("post").targetId(41L)
                        .decision(ReportStatus.NORMAL_HANDLED).remark(text).build();
                assertEquals("/problems/conflict", assertThrows(ContractProblemException.class,
                        () -> service.resolveCase(decision)).getType());
            }
            var ordinary = ResolveReportCommand.builder().operatorId(7L).targetType("post").targetId(41L)
                    .decision(ReportStatus.NORMAL_HANDLED).remark("中".repeat(256)).build();
            var violation = ResolveReportCommand.builder().operatorId(7L).targetType("post").targetId(41L)
                    .decision(ReportStatus.VIOLATION_HANDLED).remark("😀".repeat(256)).build();
            assertTooLong(service, ordinary);
            ordinary.setRemark(" " + "中".repeat(255));
            assertTooLong(service, ordinary);
            assertTooLong(service, violation);
            for (String action : List.of("NONE", "TAKE_DOWN")) {
                violation.setContentAction(action);
                assertTooLong(service, violation);
            }
            AdminAuditJournal journal = AopTestUtils.getUltimateTargetObject(context.getBean(AdminAuditJournal.class));
            verifyNoInteractions(context.getBean(ContentModeration.class), context.getBean(ReportMapper.class),
                    context.getBean(ReportResolutionMapper.class), context.getBean(NotifyService.class), journal);
        }
    }

    private static void assertTooLong(ReportCaseDecisions service, ResolveReportCommand decision) {
        var denied = assertThrows(ContractProblemException.class, () -> service.resolveCase(decision));
        assertEquals("/problems/conflict", denied.getType());
        assertEquals("结案备注长度必须在4到255个字符之间", denied.getMessage());
    }
}
