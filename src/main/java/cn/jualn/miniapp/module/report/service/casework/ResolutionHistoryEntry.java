package cn.jualn.miniapp.module.report.service.casework;
import java.time.OffsetDateTime;
import java.util.List;
public record ResolutionHistoryEntry(Long id,Long operatorId,OffsetDateTime resolvedAt,String decision,
        String contentAction,String outcome,String remark,List<String> reportIds) { }
