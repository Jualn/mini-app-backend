package cn.jualn.miniapp.module.comment.service.community;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonalComment(CommentSubmission submission,String content,String imageUrl,String kind,cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Attribution mentorAnswer) { }
