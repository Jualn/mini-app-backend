package cn.jualn.miniapp.module.search.web;

import cn.jualn.miniapp.common.enums.TargetType;

public record SearchTabCountResponse(TargetType targetType, Long count) {}
