package cn.jualn.miniapp.module.points.model.statistics;

public record PersonStatistics(String personId,long balance,long totalGranted,long totalReversed,long applicationCount,long pendingCount,long approvedCount,long rejectedCount,long closedCount,String personName) {
    public PersonStatistics(String personId,long balance,long totalGranted,long totalReversed,long applicationCount,long pendingCount,long approvedCount,long rejectedCount,long closedCount) {this(personId,balance,totalGranted,totalReversed,applicationCount,pendingCount,approvedCount,rejectedCount,closedCount,null);}
}
