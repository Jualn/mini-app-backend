package cn.jualn.miniapp.module.points.mapper;

import java.math.BigDecimal;

public record OrganizationTotals(String organizationId,long participantCount,BigDecimal granted,BigDecimal reversed) {}
