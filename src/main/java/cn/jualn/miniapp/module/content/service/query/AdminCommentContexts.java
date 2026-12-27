package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.content.mapper.AdminCommentContextRow;
import cn.jualn.miniapp.module.content.mapper.AdminContentMapper;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Attach only relation previews within the independently proven management scope. */
final class AdminCommentContexts {
    private AdminCommentContexts() {}

    static void attach(AdminContentMapper mapper, Decision decision, List<? extends AdminContentItem> items) {
        var comments = items.stream().filter(item -> "comment".equals(item.getType())).toList();
        if (comments.isEmpty()) return;
        boolean ordinaryPostRead = decision.allows("content:read", "POST");
        var ids = comments.stream().map(AdminContentItem::getId).distinct().toList();
        Map<Long, AdminCommentContextRow> rows = mapper.selectCommentContexts(ids, ordinaryPostRead).stream()
                .collect(Collectors.toMap(AdminCommentContextRow::getCommentId, Function.identity()));
        for (var item : comments) {
            var row = rows.get(item.getId());
            var target = item.getManagementTarget();
            if (row == null || target == null || !target.namespace().equals(row.getTargetKind())) continue;
            var readablePost = ordinaryPostRead && "POST".equals(row.getTargetKind())
                    && item.getGrowthRecord() == null && row.getTargetId() != null
                    && target.businessTarget() != null && "PLATFORM".equals(target.businessTarget().type());
            var readableReply = readablePost && "REPLY".equals(row.getLevel()) && row.getParentCommentId() != null;
            item.setCommentContext(new AdminContentItem.CommentContext(row.getTargetKind(), row.getLevel(),
                    readablePost ? row.getTargetId().toString() : null,
                    readablePost ? row.getTargetTitle() : null,
                    readablePost ? row.getTargetContentPreview() : null,
                    readableReply ? row.getParentCommentId().toString() : null,
                    readableReply ? row.getParentContentPreview() : null,
                    readableReply ? row.getParentAuthorName() : null));
        }
    }
}
