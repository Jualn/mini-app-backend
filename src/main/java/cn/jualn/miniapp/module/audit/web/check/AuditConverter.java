package cn.jualn.miniapp.module.audit.web.check;

import cn.jualn.miniapp.common.mapper.EnumConverter;
import cn.jualn.miniapp.module.audit.api.AuditCheckResult;
import cn.jualn.miniapp.module.audit.api.CheckMediaCommand;
import cn.jualn.miniapp.module.audit.service.check.CheckTextCommand;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Legacy requests do not supply a trusted scene or reservation ID. Do not synthesize either. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = org.mapstruct.ReportingPolicy.ERROR, uses = {EnumConverter.class, cn.jualn.miniapp.module.audit.model.AuditEnumMappings.class, cn.jualn.miniapp.module.media.model.MediaEnumMappings.class})
public interface AuditConverter {

    @Mapping(target = "auditLogId", ignore = true)
    @Mapping(target = "auditScene", ignore = true)
    CheckTextCommand toTextCommand(AuditTextCheckRequest request);

    @Mapping(target = "auditLogId", ignore = true)
    @Mapping(target = "auditScene", ignore = true)
    CheckMediaCommand toMediaCommand(AuditMediaCheckRequest request);

    AuditCheckResponse toCheckResponse(AuditCheckResult result);
}
