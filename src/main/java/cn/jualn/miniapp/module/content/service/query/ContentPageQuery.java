package cn.jualn.miniapp.module.content.service.query;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class ContentPageQuery {
    private String keyword;
    private String growthType;
    private String growthOrganizationId;
    private String postType;
    private Long categoryId;
    private Long topicId;
    private String type;
    private String status;
    private String feature;
    private String sort;
    private String cursor;
    private Integer pageSize;
}
