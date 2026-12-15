package cn.jualn.miniapp.module.audit.service.review;

import java.util.List;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ReviewQueuePage {
    private List<ReviewQueueItem> items;
    private Long total;
    private Summary summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;

    @Data
    @Builder
    public static class Summary {
        private Long pending;
        private Long highRisk;
        private Long todayCompleted;
        private Long oldestWaitingMinutes;
    }
}
