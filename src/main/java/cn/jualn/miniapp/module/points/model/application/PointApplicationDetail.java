package cn.jualn.miniapp.module.points.model.application;

import cn.jualn.miniapp.module.points.model.ledger.ApplicationAccounting;
import java.time.LocalDateTime;
import java.util.List;

public record PointApplicationDetail(long applicationId,long applicantUserId,String title,String description,List<String> fileIds,
        ApplicationStatus status,LocalDateTime createdAt,Long reviewerUserId,LocalDateTime reviewedAt,String reviewNote,Integer awardedPoints,Long grantLedgerId,
        String acceptingOrganizationId,String membershipId,LocalDateTime closedAt,Long closedByUserId,String closureReason,String personId,String submittedBindingId,String personName,String acceptingOrganizationName,ApplicationAccounting accounting,ApplicationManagement management) {
    public PointApplicationDetail(long applicationId,long applicantUserId,String title,String description,List<String> fileIds,ApplicationStatus status,LocalDateTime createdAt,Long reviewerUserId,LocalDateTime reviewedAt,String reviewNote,Integer awardedPoints,Long grantLedgerId,String acceptingOrganizationId,String membershipId,LocalDateTime closedAt,Long closedByUserId,String closureReason,String personId,String submittedBindingId,String personName,String acceptingOrganizationName,ApplicationAccounting accounting) {
        this(applicationId,applicantUserId,title,description,fileIds,status,createdAt,reviewerUserId,reviewedAt,reviewNote,awardedPoints,grantLedgerId,acceptingOrganizationId,membershipId,closedAt,closedByUserId,closureReason,personId,submittedBindingId,personName,acceptingOrganizationName,accounting,null);
    }
    public PointApplicationDetail managed(ApplicationManagement value) {
        return new PointApplicationDetail(applicationId,applicantUserId,title,description,fileIds,status,createdAt,reviewerUserId,reviewedAt,reviewNote,awardedPoints,grantLedgerId,acceptingOrganizationId,membershipId,closedAt,closedByUserId,closureReason,personId,submittedBindingId,personName,acceptingOrganizationName,accounting,value);
    }
    public PointApplicationDetail(long applicationId,long applicantUserId,String title,String description,List<String> fileIds,ApplicationStatus status,LocalDateTime createdAt,Long reviewerUserId,LocalDateTime reviewedAt,String reviewNote,Integer awardedPoints,Long grantLedgerId,String acceptingOrganizationId,String membershipId,LocalDateTime closedAt,Long closedByUserId,String closureReason,String personId,String submittedBindingId) {
        this(applicationId,applicantUserId,title,description,fileIds,status,createdAt,reviewerUserId,reviewedAt,reviewNote,awardedPoints,grantLedgerId,acceptingOrganizationId,membershipId,closedAt,closedByUserId,closureReason,personId,submittedBindingId,null,null,null);
    }
    public PointApplicationDetail(long applicationId,long applicantUserId,String title,String description,List<String> fileIds,ApplicationStatus status,LocalDateTime createdAt,
            Long reviewerUserId,LocalDateTime reviewedAt,String reviewNote,Integer awardedPoints,Long grantLedgerId) {
        this(applicationId,applicantUserId,title,description,fileIds,status,createdAt,reviewerUserId,reviewedAt,reviewNote,awardedPoints,grantLedgerId,null,null,null,null,null,null,null);
    }
}
