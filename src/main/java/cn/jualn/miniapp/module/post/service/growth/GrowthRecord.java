package cn.jualn.miniapp.module.post.service.growth;

import cn.jualn.miniapp.module.post.model.PostCategory;
import cn.jualn.miniapp.module.post.model.PostTopic;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.*;
import java.util.List;

public final class GrowthRecord {
    private GrowthRecord() {}
    public record Link(long postId,String personId,String organizationId,String recordType) {}
    public record Create(String organizationId,String recordType,String title,String content,List<Long> mediaIds,Long categoryId,List<Long> topicIds) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Lifecycle(OffsetDateTime acceptedAt,String submissionVersion,@JsonInclude(JsonInclude.Include.ALWAYS) String effectiveVersion,String visibility,String safety,boolean authorDeleted,boolean adminHidden,OffsetDateTime temporaryVisibleUntil) {}
    public record Record(Link link,UserSimpleBO author,String title,String content,List<cn.jualn.miniapp.module.media.api.growth.GrowthMedia.File> media,OffsetDateTime publishedAt,PostCategory category,List<PostTopic> topics,Lifecycle lifecycle,List<String> availableActions,int likeCount,int commentCount,int viewCount,int shareCount) {}
    public record Editable(long postId,String personId,String organizationId,String recordType,String title,String content,List<Long> mediaIds,Long categoryId,List<Long> topicIds) {}
}
