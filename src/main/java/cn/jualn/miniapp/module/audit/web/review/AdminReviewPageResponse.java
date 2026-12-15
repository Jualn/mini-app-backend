package cn.jualn.miniapp.module.audit.web.review;

import java.util.List;
import lombok.Data;

@Data
public class AdminReviewPageResponse {
    private List<AdminReviewItemResponse> items;
    private Long total;
    private Summary summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;

    @Data
    public static class Summary {
        private Long pending;
        private Long highRisk;
        private Long todayCompleted;
        private Long oldestWaitingMinutes;
    }
}
