package cn.jualn.miniapp.module.article.model;

import cn.jualn.miniapp.config.TimeConfig;
import java.time.LocalDateTime;

/** Article, category and favorite writes share business-zone microsecond precision. */
public final class ArticleTimestamp {
    private ArticleTimestamp() {}

    public static LocalDateTime now() {
        return LocalDateTime.now(TimeConfig.BUSINESS_ZONE).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }
}
