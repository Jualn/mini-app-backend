package cn.jualn.miniapp.module.search.service;

import cn.jualn.miniapp.common.enums.TargetType;
import java.time.LocalDateTime;

public record SearchPageQuery(String keyword, TargetType targetType, Long lastId,
                              LocalDateTime lastPublishedAt, Integer pageSize) {}
