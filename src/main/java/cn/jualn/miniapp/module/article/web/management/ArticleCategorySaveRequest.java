package cn.jualn.miniapp.module.article.web.management;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.module.article.service.taxonomy.SaveCategoryCommand;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record ArticleCategorySaveRequest(String name,Integer displayOrder,Boolean enabled,Long parentId, java.util.List<String> sceneCodes) {
 @JsonCreator(mode=JsonCreator.Mode.DELEGATING)
 public static ArticleCategorySaveRequest parse(JsonNode value) {
  StrictJsonFields.object(value,"#",Set.of("name","displayOrder","enabled","parentId","sceneCodes"),Set.of("name","displayOrder","enabled"));
  if(!value.get("displayOrder").isIntegralNumber() || !value.get("displayOrder").canConvertToInt() || !value.get("enabled").isBoolean()) StrictJsonFields.invalid("#","Invalid category fields");
  return new ArticleCategorySaveRequest(StrictJsonFields.text(value.get("name"),1,60,"#/name",true),value.get("displayOrder").intValue(),value.get("enabled").booleanValue(),value.has("parentId")?StrictJsonFields.id(value.get("parentId"),"#/parentId"):null, value.has("sceneCodes")?cn.jualn.miniapp.module.article.service.content.ArticleContentFields.scenes(value.get("sceneCodes")):null);
 }
 public SaveCategoryCommand command() { return new SaveCategoryCommand(name,displayOrder,enabled,parentId,sceneCodes); }
}
