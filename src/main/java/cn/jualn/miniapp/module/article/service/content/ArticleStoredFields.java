package cn.jualn.miniapp.module.article.service.content;

import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.model.ArticleSource;
import com.fasterxml.jackson.databind.*;
import java.util.*;

public final class ArticleStoredFields {
    private ArticleStoredFields() {}
    private static JsonNode read(String value,ObjectMapper json) {
        if(value==null) return null;
        try {return json.readTree(value);} catch(com.fasterxml.jackson.core.JsonProcessingException e) {throw new IllegalStateException("Stored Article field is invalid",e);}
    }
    /** Do not reinterpret a historical URL under today's write policy, or coerce a malformed row. */
    public static ArticleSource source(Article article, ObjectMapper json) {
        var node = read(article.getSource(), json);
        if (node == null || node.isNull()) return null;
        if (!node.isObject() || !node.path("name").isTextual()
                || (node.has("url") && !node.get("url").isTextual())
                || node.size() != (node.has("url") ? 2 : 1)) {
            throw new IllegalStateException("Stored Article source is invalid");
        }
        return ArticleContentFields.sourceValue(node);
    }

    public static List<Long> files(Article article,ObjectMapper json) {return article.getAttachmentIds()==null?List.of():ArticleContentFields.files(read(article.getAttachmentIds(),json));}
    public static List<String> scenes(String value,ObjectMapper json) {return value==null?List.of():ArticleContentFields.scenes(read(value,json));}
    public static String encode(Object value,ObjectMapper json) {
        try {return value==null?null:json.writeValueAsString(value);} catch(com.fasterxml.jackson.core.JsonProcessingException e) {throw new IllegalStateException(e);}
    }
}
