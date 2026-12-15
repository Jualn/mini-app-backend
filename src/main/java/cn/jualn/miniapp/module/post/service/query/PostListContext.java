package cn.jualn.miniapp.module.post.service.query;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import java.util.*;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PostListContext {
    private Map<Long, UserSimpleBO> userMap;
    private Map<Long, Boolean> likedMap;
    private Map<Long, Integer> likeCountMap;
    private Map<Long, Integer> viewCountMap;
    private Map<Long, List<AttachmentSummary>> attachmentMap;
}

