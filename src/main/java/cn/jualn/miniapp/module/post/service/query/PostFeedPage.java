package cn.jualn.miniapp.module.post.service.query;

import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.module.post.model.PostSummary;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public class PostFeedPage extends PageResult<PostSummary> {
    private final String cursor;

    public PostFeedPage(List<PostSummary> list, boolean more, Long next, String cursor) {
        super(list, more, next);
        this.cursor = cursor;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String getCursor() {
        return cursor;
    }
}
