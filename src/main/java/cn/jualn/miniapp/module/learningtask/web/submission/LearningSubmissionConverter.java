package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.learningtask.model.SubmissionDetail;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads.AssignmentView;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissionQueries;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningAssignmentConverter;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

@Component
public class LearningSubmissionConverter {
    private final LearningAssignmentConverter assignments;

    public LearningSubmissionConverter(LearningAssignmentConverter assignments) {
        this.assignments = assignments;
    }

    public SubmissionPageResponse history(LearningTaskSubmissionQueries.SubmissionPage page) {
        return new SubmissionPageResponse(page.items().stream().map(this::submission).toList(),
                page.page(), page.pageSize(), page.totalItems());
    }

    public ReviewPageResponse queue(LearningTaskSubmissionQueries.ReviewPage page) {
        return new ReviewPageResponse(page.items().stream().map(this::review).toList(),
                page.page(), page.pageSize(), page.totalItems());
    }

    public ReviewDetailResponse review(LearningTaskSubmissionQueries.ReviewRead read) {
        var detail = assignments.mine(new AssignmentView(read.facts().task(), read.facts().assignment()));
        return new ReviewDetailResponse(detail.task(), detail.assignment(),
                submission(read.facts().submission()), read.submitterSummary());
    }

    public SubmissionResponse submission(SubmissionDetail s) {
        return new SubmissionResponse(id(s.submissionId()),id(s.assignmentId()),s.attempt(),"MATERIAL",s.text(),
                s.fileIds().isEmpty()?null:s.fileIds().stream().map(this::id).toList(),time(s.confirmedAt()),time(s.submittedAt()),
                s.reviewStatus().name(),time(s.reviewedAt()),nullable(s.reviewedBy()),s.reviewReason(),id(s.submittedByUserId()),s.subject(),s.bindingId());
    }

    public String time(LocalDateTime value) { return value==null?null:value.atZone(TimeConfig.BUSINESS_ZONE).format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME); }
    private String id(long value) { return Long.toString(value); }
    private String nullable(Long value) { return value==null?null:value.toString(); }
}
