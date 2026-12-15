package cn.jualn.miniapp.module.learningtask.web.submission;

import java.util.List;

public record ReviewPageResponse(List<ReviewDetailResponse> items, int page, int pageSize, int totalItems) {
}
