package cn.jualn.miniapp.module.report.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.report.bo.ReportBO;
import cn.jualn.miniapp.module.report.converter.ReportConverter;
import cn.jualn.miniapp.module.report.dto.request.ReportCreateRequest;
import cn.jualn.miniapp.module.report.dto.request.ReportPageQuery;
import cn.jualn.miniapp.module.report.service.ReportService;
import cn.jualn.miniapp.module.report.vo.MyReportVO;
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

    private final ReportService reportService;
    private final ReportConverter reportConverter;

    @SaCheckLogin
    @PostMapping
    public ResponseEntity<CreatedReport> createReport(@Valid @RequestBody ReportCreateRequest request) {
        var report = reportService.createReport(reportConverter.toBO(request));
        return HttpResponses.created(URI.create("/v1/reports/me/" + report.getId()), new CreatedReport(report.getId()));
    }

    public record CreatedReport(Long reportId) { }

    @SaCheckLogin
    @GetMapping("/me")
    public ResponseEntity<PageResult<MyReportVO>> pageCurrentUserReports(@Valid ReportPageQuery query) {
        PageResult<ReportBO> pageResult = reportService.pageCurrentUserReports(reportConverter.toBO(query));
        return HttpResponses.noStore(PageResult.of(pageResult.getList().stream().map(this::personal).toList(),
                pageResult.getHasMore(), pageResult.getNextCursor()));
    }
    @SaCheckLogin @GetMapping("/me/{reportId}")
    public ResponseEntity<MyReportVO> getMine(@PathVariable long reportId) {
        return HttpResponses.noStore(personal(reportService.getMyReport(reportId)));
    }
    private MyReportVO personal(ReportBO r) {
        if(r.getOutcome()==null && r.getStatus()!=cn.jualn.miniapp.module.report.enums.ReportStatus.PENDING) throw cn.jualn.miniapp.module.post.PostProblems.problem(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"service-unavailable","Historical report outcome cannot be established");
        return new MyReportVO(r.getId(),r.getTargetType(),r.getTargetId(),r.getReason(),r.getRemark(),r.getStatus(),r.getCreatedAt(),r.getHandledAt(),r.getOutcome()==null?"PENDING":r.getOutcome());
    }

}
