package cn.jualn.miniapp.module.comment.service.article;

import java.util.List;

public record ArticleCommentPage(List<ArticleCommentDetail> items,String nextCursor) {}
