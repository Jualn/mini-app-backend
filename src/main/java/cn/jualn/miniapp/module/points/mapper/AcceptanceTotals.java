package cn.jualn.miniapp.module.points.mapper;

import java.math.BigDecimal;

public record AcceptanceTotals(String organizationId,long applicationCount,BigDecimal granted,BigDecimal reversed) {}
