package cn.jualn.miniapp.module.comment.service.article;

public record CreateArticleCommentCommand(String content,Long parentId,Long replyToCommentId) {}
