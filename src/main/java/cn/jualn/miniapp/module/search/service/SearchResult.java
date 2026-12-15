package cn.jualn.miniapp.module.search.service;

import cn.jualn.miniapp.common.enums.TargetType;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class SearchResult {

    private TargetType targetType;

    private Long targetId;

    private String title;

    private String summary;

    private Integer likeCount;

    private Integer commentCount;

    private Integer viewCount;

    private LocalDateTime publishedAt;
}
