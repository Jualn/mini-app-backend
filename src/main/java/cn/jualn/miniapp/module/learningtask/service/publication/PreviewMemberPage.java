package cn.jualn.miniapp.module.learningtask.service.publication;

import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import java.util.List;

public record PreviewMemberPage(List<PreviewMember> items, int page, int pageSize, int totalItems) {
}
