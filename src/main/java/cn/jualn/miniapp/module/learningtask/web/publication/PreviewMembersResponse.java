package cn.jualn.miniapp.module.learningtask.web.publication;

import java.util.List;

public record PreviewMembersResponse(List<PreviewMemberResponse> items, int page, int pageSize, int totalItems) {
}
