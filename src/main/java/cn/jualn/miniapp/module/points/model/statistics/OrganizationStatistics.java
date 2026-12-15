package cn.jualn.miniapp.module.points.model.statistics;

public record OrganizationStatistics(String organizationId,long participantCount,long balance,long totalGranted,long totalReversed,String organizationName) {
    public OrganizationStatistics(String organizationId,long participantCount,long balance,long totalGranted,long totalReversed) {this(organizationId,participantCount,balance,totalGranted,totalReversed,null);}
}
