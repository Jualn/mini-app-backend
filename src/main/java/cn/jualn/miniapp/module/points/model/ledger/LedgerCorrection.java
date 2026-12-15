package cn.jualn.miniapp.module.points.model.ledger;

import java.time.LocalDateTime;

public record LedgerCorrection(String correctionId,long applicationId,String personId,long originalLedgerId,long operatorUserId,
        String reason,String basis,LocalDateTime createdAt,LedgerEntry reversal,LedgerEntry replacement) {}
