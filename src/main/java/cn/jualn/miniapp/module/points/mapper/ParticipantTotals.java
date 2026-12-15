package cn.jualn.miniapp.module.points.mapper;

import java.math.BigDecimal;

public record ParticipantTotals(String personId,BigDecimal granted,BigDecimal reversed,long applicationCount,long pendingCount,long approvedCount,long rejectedCount,long closedCount,String personName) {}
