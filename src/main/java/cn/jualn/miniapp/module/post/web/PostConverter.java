package cn.jualn.miniapp.module.post.web;

import cn.jualn.miniapp.module.post.model.PostDetail;
import cn.jualn.miniapp.module.post.service.author.CreatePostCommand;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PostConverter {
    CreatePostCommand toCreateCommand(PostCreateRequest request);

    cn.jualn.miniapp.module.post.service.query.PostFeedQuery toFeedQuery(cn.jualn.miniapp.module.post.web.PostPageRequest query);

    cn.jualn.miniapp.module.post.service.author.EditPostCommand toEditCommand(cn.jualn.miniapp.module.post.web.PostEditRequest request);

    PostDetailResponse toDetailResponse(PostDetail detail);
}
