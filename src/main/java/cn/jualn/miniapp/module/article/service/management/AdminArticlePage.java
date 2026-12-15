package cn.jualn.miniapp.module.article.service.management;

import cn.jualn.miniapp.module.article.model.ArticleDetail;
import java.util.List;

public record AdminArticlePage(List<ArticleDetail> items, int page, int pageSize, long totalItems) {}
