package cn.jualn.miniapp.module.comment.service.article;

import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import java.time.LocalDateTime;

public record ArticleCommentDetail(Long id,Long articleId,String content,UserSimpleBO author,LocalDateTime createdAt,
 Long parentId,Long replyToCommentId,long likeCount,boolean liked,long replyCount) {}
