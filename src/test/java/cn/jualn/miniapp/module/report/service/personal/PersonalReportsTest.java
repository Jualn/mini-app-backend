package cn.jualn.miniapp.module.report.service.personal;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.report.entity.Report;
import cn.jualn.miniapp.module.report.model.ReportReason;
import cn.jualn.miniapp.module.report.model.ReportStatus;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PersonalReportsTest {

    @org.junit.jupiter.api.BeforeAll
    static void initializeMapping() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""), Report.class);
    }

    @Mock private ReportMapper reportMapper;
    @Mock private SubjectExistenceService targetValidator;
    @Mock private PostPublicAccess posts;
    @Mock private cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess targets;
    @InjectMocks private PersonalReports service;

    @BeforeEach
    void setUp() {
        UserContext.setUserId(10L);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void createReport_shouldPersistAndReturnResult() {
        // MySQL supplies these defaults; this unit fixture does not execute INSERT.
        org.mockito.Mockito.doAnswer(invocation -> {
            Report row = invocation.getArgument(0);
            row.setStatus(ReportStatus.PENDING.getCode());
            row.setCreatedAt(LocalDateTime.now());
            return 1;
        }).when(reportMapper).insert(any(Report.class));

        CreateReportCommand request = CreateReportCommand.builder()
                .targetType(TargetType.POST)
                .targetId(100L)
                .reason(ReportReason.ADVERTISEMENT)
                .remark("spam")
                .build();

        PersonalReport result = service.createReport(request);

        ArgumentCaptor<Report> captor = ArgumentCaptor.forClass(Report.class);
        var order = org.mockito.Mockito.inOrder(posts, reportMapper);
        order.verify(posts).require(100L, true);
        order.verify(reportMapper).insert(captor.capture());
        org.mockito.Mockito.verifyNoInteractions(targetValidator, targets);
        Report saved = captor.getValue();
        assertEquals(10L, saved.getReporterId());
        assertEquals(ReportStatus.PENDING.getCode(), saved.getStatus());
        assertNotNull(saved.getCreatedAt());
        assertEquals(100L, saved.getTargetId());
        assertEquals(TargetType.POST.getCode(), saved.getTargetType());
        assertEquals(ReportReason.ADVERTISEMENT.getCode(), saved.getReason());
        assertEquals("spam", saved.getRemark());
        assertEquals(10L, result.getReporterId());
    }

    @Test
    void createReport_shouldRejectDuplicate() {
        doThrow(new DuplicateKeyException("dup")).when(reportMapper).insert(any(Report.class));

        CreateReportCommand request = CreateReportCommand.builder()
                .targetType(TargetType.POST)
                .targetId(100L)
                .reason(ReportReason.ADVERTISEMENT)
                .build();

        assertEquals(409, assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class, () -> service.createReport(request)).getStatus().value());
    }

    @Test
    void pageCurrentUserReports_shouldReturnNextCursor() {
        when(reportMapper.selectList(any())).thenReturn(List.of(
                Report.builder().id(29L).reporterId(10L).status(0).createdAt(LocalDateTime.now()).build(),
                Report.builder().id(28L).reporterId(10L).status(0).createdAt(LocalDateTime.now()).build(),
                Report.builder().id(27L).reporterId(10L).status(0).createdAt(LocalDateTime.now()).build()
        ));

        PersonalReportQuery query = new PersonalReportQuery();
        query.setPageSize(2);
        query.setLastId(30L);

        PageResult<PersonalReport> result = service.pageCurrentUserReports(query);

        assertEquals(2, result.getList().size());
        assertEquals(28L, result.getNextCursor());
        assertEquals(Boolean.TRUE, result.getHasMore());
        assertEquals(10L, result.getList().get(0).getReporterId());
    }



    @Test
    void commentReportLocksTheCommentRatherThanConsultingTheExistenceCache() {
        service.createReport(CreateReportCommand.builder().targetType(TargetType.COMMENT)
                .targetId(17L).reason(ReportReason.OTHER).build());
        verify(targets).requirePublic(17L, true);
        org.mockito.Mockito.verifyNoInteractions(targetValidator, posts);
    }

    @Test
    void myReportHidesForeignRecordsAndPreservesTheRecordedOutcome() {
        Report row = Report.builder().id(42L).reporterId(11L).status(1)
                .outcome("UPHELD_RETAINED").build();
        when(reportMapper.selectById(42L)).thenReturn(row);
        assertEquals("/problems/not-found", assertThrows(ContractProblemException.class,
                () -> service.getMyReport(42L)).getType());
        row.setReporterId(10L);
        assertEquals("UPHELD_RETAINED", service.getMyReport(42L).getOutcome());
    }

    @Test
    void legacyUserHistoryIsNotARequestToAuthorizeANewTarget() {
        Report row = Report.builder().id(51L).reporterId(10L)
                .targetType(TargetType.USER.getCode()).targetId(300L)
                .status(ReportStatus.PENDING.getCode()).build();
        when(reportMapper.selectById(51L)).thenReturn(row);

        var pending = service.getMyReport(51L);
        assertEquals(TargetType.USER, pending.getTargetType());
        assertEquals("PENDING", pending.outcomeForReporter());
        row.setStatus(ReportStatus.NORMAL_HANDLED.getCode());
        var historical = service.getMyReport(51L);
        assertEquals(503, assertThrows(ContractProblemException.class,
                historical::outcomeForReporter).getStatus().value());
        org.mockito.Mockito.verifyNoInteractions(targets, targetValidator, posts);
    }
}
