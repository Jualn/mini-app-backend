package cn.jualn.miniapp.module.article.model;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.EqualsAndHashCode;

/** Immutable attribution. The previous safety input was the compact JSON in input/storage order. */
@EqualsAndHashCode(of = {"name", "url"})
public final class ArticleSource {
    private final String name;
    private final String url;
    private final boolean urlFirst;

    public ArticleSource(String name, String url) {
        this(name, url, false);
    }

    public ArticleSource(String name, String url, boolean urlFirst) {
        this.name = name;
        this.url = url;
        this.urlFirst = urlFirst;
    }

    public String name() { return name; }
    public String url() { return url; }

    /** A fresh representation for existing JSON storage and safety checks, never mutable source state. */
    @JsonValue
    public ObjectNode fields() {
        var result = JsonNodeFactory.instance.objectNode();
        if (urlFirst && url != null) result.put("url", url);
        result.put("name", name);
        if (!urlFirst && url != null) result.put("url", url);
        return result;
    }
}
