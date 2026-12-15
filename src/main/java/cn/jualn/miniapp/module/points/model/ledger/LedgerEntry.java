package cn.jualn.miniapp.module.points.model.ledger;

import java.time.LocalDateTime;

public record LedgerEntry(long ledgerId,long applicantUserId,long applicationId,LedgerEntryKind kind,int pointsDelta,long operatorUserId,
        String reason,Long originalLedgerId,LocalDateTime createdAt,String acceptingOrganizationId,String membershipId,String personId,String submittedBindingId,String correctionId,String basis) {
    public LedgerEntry(long ledgerId,long applicantUserId,long applicationId,LedgerEntryKind kind,int pointsDelta,long operatorUserId,String reason,Long originalLedgerId,LocalDateTime createdAt,String acceptingOrganizationId,String membershipId,String personId,String submittedBindingId) {
        this(ledgerId,applicantUserId,applicationId,kind,pointsDelta,operatorUserId,reason,originalLedgerId,createdAt,acceptingOrganizationId,membershipId,personId,submittedBindingId,null,null);
    }
    public LedgerEntry(long ledgerId,long applicantUserId,long applicationId,LedgerEntryKind kind,int pointsDelta,long operatorUserId,String reason,Long originalLedgerId,LocalDateTime createdAt) {
        this(ledgerId,applicantUserId,applicationId,kind,pointsDelta,operatorUserId,reason,originalLedgerId,createdAt,null,null,null,null);
    }
}
