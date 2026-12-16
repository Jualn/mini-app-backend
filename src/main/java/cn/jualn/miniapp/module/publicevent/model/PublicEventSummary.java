package cn.jualn.miniapp.module.publicevent.model;

import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 公开列表卡片；不加载正文、附件、联系人或个人关系。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicEventSummary {
    private Long id;
    private String title;
    private String summary;
    private Integer eventType;
    private String sourceName;
    private String sourceUrl;
    private String officialUrl;
    private Integer publishStatus;
    private Integer lifecycleStatus;
    private TimelineFactBO cardTimeline;
}
