package cn.jualn.miniapp.module.report.web.personal;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.report.service.personal.PersonalReport;
import cn.jualn.miniapp.module.report.service.personal.CreateReportCommand;
import cn.jualn.miniapp.module.report.service.personal.PersonalReportQuery;
import cn.jualn.miniapp.module.report.service.personal.PersonalReports;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 举报接口。
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/reports")
public class ReportController {

    private final PersonalReports reports;

    @SaCheckLogin
    @PostMapping
    public ResponseEntity<CreatedReport> createReport(@Valid @RequestBody ReportCreateRequest request) {
        var report = reports.createReport(CreateReportCommand.builder()
                .targetType(request.getTargetType()).targetId(request.getTargetId())
                .reason(request.getReason()).remark(request.getRemark()).build());
        return HttpResponses.created(URI.create("/v1/reports/me/" + report.getId()), new CreatedReport(report.getId()));
    }

    public record CreatedReport(Long reportId) { }

    @SaCheckLogin
    @GetMapping("/me")
    public ResponseEntity<PageResult<MyReportResponse>> pageCurrentUserReports(@Valid ReportPageRequest query) {
        PageResult<PersonalReport> pageResult = reports.pageCurrentUserReports(PersonalReportQuery.builder()
                .targetType(query.getTargetType()).targetId(query.getTargetId()).status(query.getStatus())
                .lastId(query.getLastId()).pageSize(query.getPageSize()).build());
        return HttpResponses.noStore(PageResult.of(pageResult.getList().stream().map(MyReportResponse::from).toList(),
                pageResult.getHasMore(), pageResult.getNextCursor()));
    }

    @SaCheckLogin
    @GetMapping("/me/{reportId}")
    public ResponseEntity<MyReportResponse> getMine(@PathVariable long reportId) {
        return HttpResponses.noStore(MyReportResponse.from(reports.getMyReport(reportId)));
    }
}
