package cn.jualn.miniapp.module.content.service.query;

import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class AdminContentPage {
    private List<AdminContentItem> items;
    private Summary summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;

    @Value
    @Builder
    public static class Summary {
        private Long published;
        private Long pending;
        private Long reported;
        private Long removedToday;
    }
}
