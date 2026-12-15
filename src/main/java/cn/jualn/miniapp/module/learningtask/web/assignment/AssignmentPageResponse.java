package cn.jualn.miniapp.module.learningtask.web.assignment;

import java.util.List;

public record AssignmentPageResponse(List<AssignmentResponse> items, int page, int pageSize, int totalItems) {
}
