package cn.jualn.miniapp.module.points.model.ledger;

import java.time.LocalDateTime;

public record LedgerBalance(String personId,long balance,long totalGranted,long totalReversed,LocalDateTime evaluatedAt) {}
