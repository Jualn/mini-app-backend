package cn.jualn.miniapp.module.audit.service.reservation;

import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.audit.api.ReserveAuditCommand;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditSource;
import cn.jualn.miniapp.module.audit.service.safety.SafetyReviewIntake;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MobileWebManualReviewTest {
    @Test
    void createsManualTaskWithoutCallingTheWechatJobSystem() {
        var logs = mock(ContentAuditLogMapper.class);
        var jobs = mock(JobService.class);
        var reviews = mock(SafetyReviewIntake.class);
        var reservations = new AuditReservations(logs, jobs, reviews);
        when(logs.insert(any(ContentAuditLog.class))).thenAnswer(call -> {
            ContentAuditLog log = call.getArgument(0);
            assertEquals(AuditSource.WEB_MANUAL_INTAKE.getCode(), log.getAuditSource());
            log.setId(12L);
            return 1;
        });
        var input = ReserveAuditCommand.builder().auditScene(AuditScene.POST).targetId(4L).textContent("Question").manualOnly(true).build();
        var result = reservations.reserveAuditLogs(input);
        assertTrue(result.hasAuditTask());
        assertEquals(12L, result.getManualTaskId());
        assertTrue(result.getTextAuditLogIds().isEmpty());
        verifyNoInteractions(jobs);
        verify(reviews).reserve(input, result);
    }
}
