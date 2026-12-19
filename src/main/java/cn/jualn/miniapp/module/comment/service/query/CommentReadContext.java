package cn.jualn.miniapp.module.comment.service.query;

import cn.jualn.miniapp.module.user.model.UserBrief;
import java.util.*;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class CommentReadContext {
    private Map<Long, UserBrief> userMap;
    private Map<Long, UserBrief> replyUserMap;
    private Map<Long, Boolean> likedMap;
    private Map<Long, Integer> likeCountMap;
    private Map<Long, List<ReplySummary>> previewRepliesMap;
}
