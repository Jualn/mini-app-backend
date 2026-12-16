package cn.jualn.miniapp.module.home.web;

import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.module.home.model.BannerTarget;
import cn.jualn.miniapp.module.home.model.BannerTarget.Type;
import cn.jualn.miniapp.module.home.service.banner.HomeBannerConfiguration;
import cn.jualn.miniapp.module.home.service.banner.HomeBannerConfiguration.Item;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.node.NullNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.home.service.banner.HomeBannerConfiguration.invalid;

/**
 * Capture the JSON syntax at the HTTP boundary, including an explicit null.
 * Strict fields and references are resolved only after authorization, lock and If-Match.
 */
@JsonDeserialize(using = HomeBannerRequest.Json.class)
public final class HomeBannerRequest {
    private final JsonNode body;

    private HomeBannerRequest(JsonNode body) {
        this.body = body;
    }

    public static final class Json extends JsonDeserializer<HomeBannerRequest> {
        @Override
        public HomeBannerRequest getNullValue(DeserializationContext context) {
            return new HomeBannerRequest(NullNode.getInstance());
        }

        @Override
        public HomeBannerRequest deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            return new HomeBannerRequest(parser.getCodec().readTree(parser));
        }
    }

    public HomeBannerConfiguration configuration() {
        if (!fields(body, Set.of("items")) || !body.path("items").isArray() || body.path("items").size() > 3)
            throw invalid("#/items", "INVALID_VALUE");
        List<Item> rows = new ArrayList<>();
        Set<BannerTarget> seen = new HashSet<>();
        for (var item : body.path("items")) {
            String path = "#/items/" + rows.size();
            if (!fields(item, Set.of("target", "enabled", "titleOverride", "coverAttachmentId"))
                    || !item.path("enabled").isBoolean()) throw invalid(path, "INVALID_VALUE");
            var target = item.path("target");
            if (!fields(target, Set.of("targetType", "targetId")) || !target.path("targetType").isTextual())
                throw invalid(path + "/target", "INVALID_VALUE");
            Type type;
            try {
                type = Type.valueOf(target.path("targetType").textValue());
            } catch (IllegalArgumentException e) {
                throw invalid(path + "/target/targetType", "INVALID_VALUE");
            }
            long id = reference(target.path("targetId"), path + "/target/targetId");
            var bannerTarget = new BannerTarget(type, id);
            if (!seen.add(bannerTarget)) throw invalid(path + "/target", "DUPLICATE_KEY");
            String title = item.has("titleOverride") ? text(item.path("titleOverride"), path + "/titleOverride", 200) : null;
            if (title != null && title.isBlank()) throw invalid(path + "/titleOverride", "INVALID_VALUE");
            Long cover = item.has("coverAttachmentId") ? reference(item.path("coverAttachmentId"), path + "/coverAttachmentId") : null;
            rows.add(new Item(bannerTarget, item.path("enabled").booleanValue(), title, cover));
        }
        return new HomeBannerConfiguration(rows);
    }

    private static boolean fields(JsonNode node, Set<String> allowed) {
        if (!node.isObject()) return false;
        var names = node.fieldNames();
        while (names.hasNext()) if (!allowed.contains(names.next())) return false;
        return true;
    }

    private static long reference(JsonNode node, String path) {
        Long id = AdminQuery.storedId(text(node, path, 128));
        if (id == null) throw invalid(path, "INVALID_REFERENCE");
        return id;
    }

    private static String text(JsonNode node, String path, int max) {
        if (!node.isTextual()) throw invalid(path, "INVALID_VALUE");
        String text = node.textValue();
        if (text.isEmpty() || text.codePointCount(0, text.length()) > max) throw invalid(path, "INVALID_VALUE");
        return text;
    }
}
