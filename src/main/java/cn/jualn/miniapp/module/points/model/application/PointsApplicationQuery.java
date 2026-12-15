package cn.jualn.miniapp.module.points.model.application;

import cn.jualn.miniapp.module.points.model.ledger.LedgerEntryKind;

public record PointsApplicationQuery(int page,int pageSize,ApplicationStatus status,LedgerEntryKind kind,Long applicationId,String search) {
    public PointsApplicationQuery(int page,int pageSize,ApplicationStatus status,LedgerEntryKind kind,Long applicationId) {this(page,pageSize,status,kind,applicationId,null);}
    public PointsApplicationQuery(int page,int pageSize,ApplicationStatus status,LedgerEntryKind kind) {this(page,pageSize,status,kind,null);}
    public long getOffset() { return ((long)page-1)*pageSize; }
}
