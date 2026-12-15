package cn.jualn.miniapp.module.learningtask.web.submission;

import java.util.List;

public record SubmissionPageResponse(List<SubmissionResponse> items, int page, int pageSize, int totalItems) {
}
