package cn.jualn.miniapp.module.interact.web.canonical;

import cn.jualn.miniapp.common.web.StrictJsonFields;
import cn.jualn.miniapp.module.comment.service.article.CreateArticleCommentCommand;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;
public record CanonicalCommentRequest(String content,Long parentId,Long replyToCommentId) {
 @JsonCreator(mode=JsonCreator.Mode.DELEGATING)
 public static CanonicalCommentRequest parse(JsonNode value) {
  StrictJsonFields.object(value,"#",Set.of("content","parentId","replyToCommentId"),Set.of("content"));
  return new CanonicalCommentRequest(StrictJsonFields.text(value.get("content"),1,1000,"#/content",true),
   value.has("parentId")?StrictJsonFields.id(value.get("parentId"),"#/parentId"):null,
   value.has("replyToCommentId")?StrictJsonFields.id(value.get("replyToCommentId"),"#/replyToCommentId"):null);
 }
 public CreateArticleCommentCommand command() { return new CreateArticleCommentCommand(content,parentId,replyToCommentId); }
}
