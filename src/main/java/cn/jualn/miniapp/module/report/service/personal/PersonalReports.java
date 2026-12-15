package cn.jualn.miniapp.module.report.service.personal;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.report.entity.Report;
import cn.jualn.miniapp.module.report.enums.ReportReason;
import cn.jualn.miniapp.module.report.enums.ReportStatus;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Reporter-bound intake and reads. Case decisions are separate management operations. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalReports {
    private static final Set<TargetType> ALLOWED_TARGET_TYPES =
            Set.of(TargetType.POST, TargetType.COMMENT, TargetType.USER);
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    private final ReportMapper reportMapper;
    private final SubjectExistenceService targetValidator;
    private final CommentTargetAccess targets;

    @Transactional(rollbackFor = Exception.class)
    public PersonalReport createReport(CreateReportCommand request) {
        Long userId = requireUserId();
        assertTargetType(request.getTargetType());
        if(request.getTargetType()==TargetType.POST) targets.requireSubject(TargetType.POST,request.getTargetId(),true);
        else if(request.getTargetType()==TargetType.COMMENT) targets.requirePublic(request.getTargetId(),true);
        else targetValidator.assertExists(request.getTargetType(), request.getTargetId());

        Report report = Report.builder()
                .reporterId(userId)
                .targetType(request.getTargetType().getCode())
                .targetId(request.getTargetId())
                .reason(request.getReason() == null ? null : request.getReason().getCode())
                .remark(request.getRemark())
                .build();

        try {
            reportMapper.insert(report);
        } catch (DuplicateKeyException e) {
            throw ContractProblemException.conflict("report-duplicate","An effective report already exists");
        }

        log.info("[ReportService.createReport][完成] userId={}, reportId={}", userId, report.getId());
        return personal(report);
    }

    public PersonalReport getMyReport(long id) {
        Report row = reportMapper.selectById(id);
        if (row == null || !Objects.equals(row.getReporterId(), requireUserId())) {
            throw ContractProblemException.notFound("举报记录不存在");
        }
        return personal(row);
    }

    public PageResult<PersonalReport> pageCurrentUserReports(PersonalReportQuery query) {
        Long reporterId = requireUserId();
        PersonalReportQuery actualQuery = query == null ? new PersonalReportQuery() : query;
        int pageSize = normalizePageSize(actualQuery.getPageSize());

        Integer targetTypeCode = actualQuery.getTargetType() == null
                ? null
                : actualQuery.getTargetType().getCode();
        Integer statusCode = actualQuery.getStatus() == null
                ? null
                : actualQuery.getStatus().getCode();
        LambdaQueryWrapper<Report> wrapper = new LambdaQueryWrapper<Report>()
                .select(Report::getId, Report::getReporterId, Report::getTargetType, Report::getTargetId,
                        Report::getReason, Report::getRemark, Report::getStatus, Report::getOutcome, Report::getHandledAt, Report::getCreatedAt)
                .eq(Report::getReporterId, reporterId)
                .eq(statusCode != null, Report::getStatus, statusCode)
                .eq(targetTypeCode != null, Report::getTargetType, targetTypeCode)
                .eq(actualQuery.getTargetId() != null, Report::getTargetId, actualQuery.getTargetId())
                .lt(actualQuery.getLastId() != null, Report::getId, actualQuery.getLastId())
                .orderByDesc(Report::getId)
                .last("LIMIT " + (pageSize + 1));

        List<Report> reports = reportMapper.selectList(wrapper);
        boolean hasMore = reports.size() > pageSize;
        if (hasMore) {
            reports = reports.subList(0, pageSize);
        }

        List<PersonalReport> list = reports.stream().map(PersonalReports::personal).toList();
        return PageResult.of(list, hasMore, list.isEmpty() ? null : list.get(list.size() - 1).getId());
    }

    private static PersonalReport personal(Report row) {
        return PersonalReport.builder()
                .id(row.getId()).reporterId(row.getReporterId())
                .targetType(TargetType.fromCode(row.getTargetType())).targetId(row.getTargetId())
                .reason(ReportReason.fromCode(row.getReason())).remark(row.getRemark())
                .status(ReportStatus.fromCode(row.getStatus())).outcome(row.getOutcome())
                .handledAt(row.getHandledAt()).createdAt(row.getCreatedAt())
                .build();
    }

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        }
        return userId;
    }

    private int normalizePageSize(Integer pageSize) {
        int actualPageSize = pageSize == null ? DEFAULT_PAGE_SIZE : pageSize;
        if (actualPageSize < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(actualPageSize, MAX_PAGE_SIZE);
    }

    private void assertTargetType(TargetType targetType) {
        if (!ALLOWED_TARGET_TYPES.contains(targetType)) {
            throw ContractProblemException.badRequest("不支持的举报对象类型");
        }
    }
}
