package cn.jualn.miniapp.module.points.model.statistics;

public record AcceptanceStatistics(String organizationId,long applicationCount,long balance,long totalGranted,long totalReversed,String organizationName) {
    public AcceptanceStatistics(String organizationId,long applicationCount,long balance,long totalGranted,long totalReversed) {this(organizationId,applicationCount,balance,totalGranted,totalReversed,null);}
}
