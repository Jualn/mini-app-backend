package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.common.enums.TargetType;

import java.time.LocalDateTime;

public record SearchHit(TargetType targetType, Long targetId, String title, String summary,
                        Integer likeCount, Integer commentCount, Integer viewCount, LocalDateTime publishedAt) {}
