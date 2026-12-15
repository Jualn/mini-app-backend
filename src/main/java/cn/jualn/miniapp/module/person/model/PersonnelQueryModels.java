package cn.jualn.miniapp.module.person.model;

import java.time.Instant;
import java.util.List;

public final class PersonnelQueryModels {
    private PersonnelQueryModels() {}

    public record Audit(String changeId,String resourceId,String operation,String operatorUserId,Instant recordedAt,String reason,
                        String verificationReference,String correctsChangeId,String verificationMethod,String sourceReference) {}
    public record Page<T>(List<T> items,int page,int pageSize,long totalItems,Instant evaluatedAt) {}
    public record Resource<T>(T value,String etag,String location,int status) {}
}
