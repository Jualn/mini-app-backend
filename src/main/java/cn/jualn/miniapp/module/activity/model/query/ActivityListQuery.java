package cn.jualn.miniapp.module.activity.model.query;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 活动分页查询业务对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActivityListQuery {

    /** Canonical opaque cursor; lastId is decoded by the Service for SQL pagination. */
    private String cursor;
    private Long lastId;
    private Integer pageSize;
    private Integer category;
    private Integer lifecycleStatus;
    /** Unknown department identity may discover campus-wide activities only. */
    private boolean campusAudienceOnly;
    /** Null preserves the legacy discovery mode. */
    private String audienceFilter;
    private String departmentId;
    private Long audienceUserId;
    private boolean anonymousDisplay;
    /**
     * 关键词，模糊匹配活动标题或简介。
     */
    private String keyword;
}
