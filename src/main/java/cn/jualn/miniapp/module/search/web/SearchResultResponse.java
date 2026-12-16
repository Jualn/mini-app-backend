package cn.jualn.miniapp.module.search.web;

import cn.jualn.miniapp.common.enums.TargetType;

import java.time.LocalDateTime;

public record SearchResultResponse(TargetType targetType, Long targetId, String title, String summary,
                                   Integer likeCount, Integer commentCount, Integer viewCount,
                                   LocalDateTime publishedAt) {}
