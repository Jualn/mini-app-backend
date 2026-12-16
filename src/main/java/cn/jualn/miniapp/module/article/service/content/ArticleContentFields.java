package cn.jualn.miniapp.module.article.service.content;

import cn.jualn.miniapp.common.web.StrictJsonFields;
import cn.jualn.miniapp.module.article.model.ArticleSource;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** Validation for the independent fields; null list is omission, empty list is explicit clearing. */
public final class ArticleContentFields {
    private ArticleContentFields() {}
    public static final Set<String> SCENES = Set.of("PARTY_NEWS", "RED_BOOK_CORNER", "RED_CLOUD_CLASSROOM", "COMPETITION_RESOURCES", "E_SAFETY", "LEARNING_MATERIALS");
    public static List<String> scenes(JsonNode node) {
        if (node == null || !node.isArray() || node.size() > 1) StrictJsonFields.invalid("#/sceneCodes", "Use at most one known scene code");
        var result = new ArrayList<String>();
        for (var item : node) {
            if (!item.isTextual() || !SCENES.contains(item.textValue())) StrictJsonFields.invalid("#/sceneCodes", "Use a known scene code");
            result.add(item.textValue());
        }
        return List.copyOf(result);
    }
    public static List<Long> files(JsonNode node) {
        if (node == null || !node.isArray() || node.size() > 9) StrictJsonFields.invalid("#/attachmentIds", "Use at most nine unique file IDs");
        var result = new ArrayList<Long>();
        for (var item : node) {
            long id = StrictJsonFields.id(item, "#/attachmentIds");
            if (result.contains(id)) StrictJsonFields.invalid("#/attachmentIds", "Duplicate file ID");
            result.add(id);
        }
        return List.copyOf(result);
    }
    public static ArticleSource source(JsonNode node) {
        if (node == null || node.isNull()) return null;
        StrictJsonFields.object(node, "#/source", Set.of("name", "url"), Set.of("name"));
        validateSourceFields(node);
        return sourceValue(node);
    }

    static ArticleSource sourceValue(JsonNode node) {
        return new ArticleSource(node.get("name").textValue(), node.path("url").textValue(),
                "url".equals(node.fieldNames().next()));
    }

    /** Recheck during preflight and in the locked write, including non-HTTP callers. */
    public static void validateSource(ArticleSource source) {
        if (source != null) validateSourceFields(source.fields());
    }

    private static void validateSourceFields(JsonNode node) {
        StrictJsonFields.text(node.get("name"), 1, 120, "#/source/name", true);
        if (node.has("url")) {
            String url = StrictJsonFields.text(node.get("url"), 1, 2048, "#/source/url", true);
            ArticleBodyCodec.safeLink(url, "#/source/url");
        }
    }
}
