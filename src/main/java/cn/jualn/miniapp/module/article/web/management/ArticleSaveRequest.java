package cn.jualn.miniapp.module.article.web.management;

import cn.jualn.miniapp.common.web.StrictJsonFields;
import cn.jualn.miniapp.module.article.model.ArticleSource;
import cn.jualn.miniapp.module.article.service.content.ArticleContentFields;
import cn.jualn.miniapp.module.article.service.management.SaveArticleCommand;
import cn.jualn.miniapp.module.article.web.ArticleConverter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Set;

public record ArticleSaveRequest(String title,String summary,Long categoryId,Long publisherId,
 Long coverAttachmentId,JsonNode body,Boolean commentsEnabled,String publisherOrgId, List<Long> attachmentIds, ArticleSource source, boolean sourcePresent) {
 @JsonCreator(mode=JsonCreator.Mode.DELEGATING)
 public static ArticleSaveRequest parse(JsonNode value) {
  StrictJsonFields.object(value,"#",Set.of("title","summary","categoryId","publisherId","publisherOrgId","coverAttachmentId","body","commentsEnabled","attachmentIds","source"),
   Set.of("title","summary","categoryId","body"));
  if(value.has("publisherId")==value.has("publisherOrgId")) StrictJsonFields.invalid("#/publisherOrgId","Exactly one publisher ID namespace is required");
  if(value.has("commentsEnabled") && !value.get("commentsEnabled").isBoolean()) StrictJsonFields.invalid("#/commentsEnabled","Boolean required");
  return new ArticleSaveRequest(StrictJsonFields.text(value.get("title"),0,120,"#/title",false),
   StrictJsonFields.text(value.get("summary"),0,500,"#/summary",false),
   value.get("categoryId").isNull()?null:StrictJsonFields.id(value.get("categoryId"),"#/categoryId"),
   value.has("publisherId")?ArticleConverter.lookupId(StrictJsonFields.text(value.get("publisherId"),1,128,"#/publisherId",false)):null,
   value.has("coverAttachmentId")?StrictJsonFields.id(value.get("coverAttachmentId"),"#/coverAttachmentId"):null,
   value.get("body"),value.has("commentsEnabled")?value.get("commentsEnabled").booleanValue():null,value.has("publisherOrgId")?StrictJsonFields.text(value.get("publisherOrgId"),1,128,"#/publisherOrgId",false):null, value.has("attachmentIds")?ArticleContentFields.files(value.get("attachmentIds")):null, ArticleContentFields.source(value.get("source")),value.has("source"));
 }
 public SaveArticleCommand command() { return new SaveArticleCommand(title,summary,categoryId,publisherId,coverAttachmentId,body,commentsEnabled,publisherOrgId,attachmentIds,source,sourcePresent); }
}
