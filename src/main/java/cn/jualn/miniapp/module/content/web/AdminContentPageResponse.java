package cn.jualn.miniapp.module.content.web;

import java.util.List;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminContentPageResponse {
    private List<AdminContentItemResponse> items;
    private Summary summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;

    @Data
    @Builder
    public static class Summary {
        private Long published;
        private Long pending;
        private Long reported;
        private Long removedToday;
    }
}
