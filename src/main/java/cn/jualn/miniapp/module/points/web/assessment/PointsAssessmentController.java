package cn.jualn.miniapp.module.points.web.assessment;

import java.util.Map;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.assessment.PointsAssessments;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.hours.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class PointsAssessmentController {
    private static final String ASSESSMENTS = ADMIN_POINTS + "/assessments";
    private final PointsAssessments assessments;

    @GetMapping(ASSESSMENTS)
    ResponseEntity<PageResult<PointsAssessments.AssessmentDetail>> list(@RequestParam String organizationId, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(assessments.list(admin(), organizationId, status, limit, cursor));
    }

    @PostMapping(ASSESSMENTS)
    ResponseEntity<?> create(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var response = assessments.create(admin(), key, body);
        return created(ASSESSMENTS + "/" + response.path("assessmentId").asText(), response);
    }

    @GetMapping(ASSESSMENTS + "/{assessmentId}")
    ResponseEntity<PointsAssessments.AssessmentDetail> get(@PathVariable String assessmentId) {
        return ok(assessments.get(admin(), assessmentId));
    }

    @PostMapping(ASSESSMENTS + "/{assessmentId}/decisions")
    ResponseEntity<?> decide(@PathVariable String assessmentId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(assessments.decide(admin(), assessmentId, key, body));
    }

    @GetMapping(MY_POINTS + "/notices")
    ResponseEntity<PageResult<PointsAssessments.NoticeDetail>> notices(@RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(assessments.notices(user(), limit, cursor));
    }

    @GetMapping(MY_POINTS + "/notices/{noticeId}/rows")
    ResponseEntity<PointsAssessments.NoticeRows> rows(@PathVariable String noticeId, @RequestParam(defaultValue = "50") int limit,
                           @RequestParam(required = false) String cursor) {
        return ok(assessments.rows(user(), noticeId, limit, cursor));
    }

    @GetMapping(MY_POINTS + "/assessment-results")
    ResponseEntity<PageResult<PointsAssessments.PersonalResult>> results(@RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(assessments.results(user(), limit, cursor));
    }
}
