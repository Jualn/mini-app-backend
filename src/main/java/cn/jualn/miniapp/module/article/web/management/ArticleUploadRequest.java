package cn.jualn.miniapp.module.article.web.management;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.module.media.model.ArticleUploadFile;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

public record ArticleUploadRequest(List<ArticleUploadFile> files) {
 @JsonCreator(mode=JsonCreator.Mode.DELEGATING)
 public static ArticleUploadRequest parse(JsonNode value) {
  StrictJsonFields.object(value,"#",Set.of("files"),Set.of("files"));
  if(!value.get("files").isArray() || value.get("files").size()<1 || value.get("files").size()>9) StrictJsonFields.invalid("#/files","Use 1..9 files");
  List<ArticleUploadFile> files=new ArrayList<>();
  for(var file:value.get("files")) {
   StrictJsonFields.object(file,"#/files",Set.of("fileName","kind","contentType","sizeBytes"),Set.of("fileName","kind","contentType","sizeBytes"));
   if(!file.get("sizeBytes").isIntegralNumber() || !file.get("sizeBytes").canConvertToLong()) StrictJsonFields.invalid("#/files/sizeBytes","Invalid byte size");
   files.add(new ArticleUploadFile(StrictJsonFields.text(file.get("fileName"),1,255,"#/files/fileName",true),
    StrictJsonFields.text(file.get("kind"),1,16,"#/files/kind",true),StrictJsonFields.text(file.get("contentType"),1,100,"#/files/contentType",true),file.get("sizeBytes").longValue()));
  }
  return new ArticleUploadRequest(List.copyOf(files));
 }
}
