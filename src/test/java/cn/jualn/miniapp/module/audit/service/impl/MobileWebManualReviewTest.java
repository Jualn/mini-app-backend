package cn.jualn.miniapp.module.audit.service.impl;

import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.audit.bo.AuditReserveBO;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.enums.AuditScene;
import cn.jualn.miniapp.module.audit.enums.AuditSourceEnum;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.service.ContentSafetyReviewService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MobileWebManualReviewTest {
    @Test
    void createsManualTaskWithoutCallingTheWechatJobSystem() {
        var logs = mock(ContentAuditLogMapper.class);
        var jobs = mock(JobService.class);
        var reviews = mock(ContentSafetyReviewService.class);
        var reservations = new AuditReservationServiceImpl(logs, jobs);
        ReflectionTestUtils.setField(reservations, "reviews", reviews);
        when(logs.insert(any(ContentAuditLog.class))).thenAnswer(call -> {
            ContentAuditLog log = call.getArgument(0);
            assertEquals(AuditSourceEnum.WEB_MANUAL_INTAKE.getCode(), log.getAuditSource());
            log.setId(12L);
            return 1;
        });
        var input = AuditReserveBO.builder().auditScene(AuditScene.POST).targetId(4L).textContent("Question").manualOnly(true).build();
        var result = reservations.reserveAuditLogs(input);
        assertTrue(result.hasAuditTask());
        assertEquals(12L, result.getManualTaskId());
        assertTrue(result.getTextAuditLogIds().isEmpty());
        verifyNoInteractions(jobs);
        verify(reviews).reserve(input, result);
    }
}
