package cn.jualn.miniapp.module.article.service.read;

import cn.jualn.miniapp.module.article.model.ArticleSummary;
import java.util.List;

public record PublicArticlePage(List<ArticleSummary> items, String nextCursor) {}
