package cn.jualn.miniapp.module.comment.web;

import cn.jualn.miniapp.module.comment.service.author.CreateCommentCommand;
import cn.jualn.miniapp.module.comment.service.query.CommentListQuery;
import cn.jualn.miniapp.module.comment.service.query.CommentSummary;
import cn.jualn.miniapp.module.comment.service.query.ReplySummary;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface CommentConverter {
    CreateCommentCommand toCommand(CommentCreateRequest request);
    CommentListQuery toQuery(CommentPageRequest query);

    CommentResponse toResponse(CommentSummary item);
    ReplyResponse toReplyResponse(ReplySummary item);
    List<CommentResponse> toResponses(List<CommentSummary> items);
    List<ReplyResponse> toReplyResponses(List<ReplySummary> items);
}
