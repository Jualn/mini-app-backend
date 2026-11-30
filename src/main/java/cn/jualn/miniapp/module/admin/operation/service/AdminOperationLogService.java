package cn.jualn.miniapp.module.admin.operation.service;


public interface AdminOperationLogService {
    void recordOfficialContentStatus(long operatorId,long id,String before,String after);
    void recordPostDictionaryChange(long operatorId, String kind, long id, String before, String after);

}
