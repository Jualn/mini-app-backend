package cn.jualn.miniapp.module.person.web;

import cn.jualn.miniapp.module.person.model.PersonnelQueryModels;


import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonnelAuditResponse(String changeId,String resourceId,String operation,String operatorUserId,Instant recordedAt,String reason,String verificationReference,String correctsChangeId,String verificationMethod,String sourceReference) {
    public static PersonnelAuditResponse from(PersonnelQueryModels.Audit b) {return new PersonnelAuditResponse(b.changeId(),b.resourceId(),b.operation(),b.operatorUserId(),b.recordedAt(),b.reason(),b.verificationReference(),b.correctsChangeId(),b.verificationMethod(),b.sourceReference());}
}
