package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.service.governance.ModerateContentCommand;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetail;
import cn.jualn.miniapp.module.content.service.governance.AdminContentAction;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.governance.ContentModeration;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetails;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.report.api.ReportTargetAuthorization;
import cn.jualn.miniapp.module.report.enums.ReportStatus;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** Lock the target before pending reports; dispose, resolve, notify and audit in the same transaction. */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportCaseDecisions {
    private final CurrentAuthorization authorization;
    private final GrowthManagementTargets growth;
    private final ReportTargetAuthorization reportTargets;
    private final ReportMapper reportMapper;
    private final ReportResolutionFacts facts;
    private final ContentModeration moderation;
    private final AdminContentDetails contentDetails;
    private final AdminAuditJournal managementAudit;

    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void resolveCase(ResolveReportCommand command) {
        if(command==null || command.getOperatorId()==null) throw ContractProblemException.conflict("conflict","操作不合法");
        if(!growth.require(command.getTargetType(),command.getTargetId(),command.getOperatorId(),"REPORT_HANDLE","report:read","report:handle"))authorization.require(command.getOperatorId(), "REPORT","report:handle");

        if (command.getTargetId() == null
                || command.getDecision() == null) {
            throw ContractProblemException.conflict("conflict", "举报案件结案参数不完整");
        }
        AdminContentType contentType = AdminContentType.fromCode(command.getTargetType());
        if (contentType == null) {
            throw ContractProblemException.badRequest("仅支持帖子和评论举报案件");
        }
        if (command.getDecision() != ReportStatus.VIOLATION_HANDLED
                && command.getDecision() != ReportStatus.NORMAL_HANDLED) {
            throw ContractProblemException.conflict("conflict", "举报案件结论不合法");
        }
        String remark = command.getRemark() == null || command.getRemark().isBlank() ? null : command.getRemark().trim();
        if (remark == null || remark.length() < 4 || remark.length() > 500) {
            throw ContractProblemException.conflict("conflict", "结案备注长度必须在4到500个字符之间");
        }

        moderation.lockReportTarget(contentType,command.getTargetId());
        Integer targetTypeCode = contentType.getTargetType().getCode();
        List<Long> pendingIds = reportMapper.selectPendingReportIdsForUpdate(
                targetTypeCode, command.getTargetId());
        if (!pendingIds.isEmpty()) managementAudit.confirmed(command.getOperatorId(),"resolveAdminReportCase","REPORT_CASE",command.getTargetType()+":"+command.getTargetId());
        if (pendingIds.isEmpty()) {
            throw ContractProblemException.conflict("conflict", "举报案件已结案");
        }

        if(command.getContentAction()!=null && !java.util.Set.of("NONE","TAKE_DOWN").contains(command.getContentAction())) throw ContractProblemException.conflict("conflict","操作不合法");
        if("TAKE_DOWN".equals(command.getContentAction()) && command.getDecision()!=ReportStatus.VIOLATION_HANDLED) throw ContractProblemException.conflict("conflict","操作不合法");
        String actualAction="NONE";
        AdminContentDetail content=null;
        try {content=contentDetails.getContentDetailForReport(contentType,command.getTargetId());}
        catch (ContractProblemException failure) {if (failure.getStatus() != HttpStatus.NOT_FOUND) throw failure;}
        boolean unavailable=content==null || "removed".equals(content.getStatus());
        boolean reportDisposal=reportTargets.mayDispose(command.getTargetType(),command.getTargetId(),command.getOperatorId());
        if("TAKE_DOWN".equals(command.getContentAction()) && !reportDisposal) moderation.authorizeDisposal(contentType,command.getTargetId(),command.getOperatorId());
        if (command.getDecision() == ReportStatus.VIOLATION_HANDLED && !"NONE".equals(command.getContentAction())) {
            if (content!=null && "published".equals(content.getStatus())) {
                actualAction="TAKE_DOWN";
                if(!reportDisposal) moderation.authorizeDisposal(contentType,command.getTargetId(),command.getOperatorId());
                var disposalCommand=ModerateContentCommand.builder()
                        .operatorId(command.getOperatorId())
                        .type(contentType)
                        .contentId(command.getTargetId())
                        .action(AdminContentAction.TAKE_DOWN)
                        .reason(remark)
                        .build();
                if(reportDisposal) moderation.executeReportTakeDown(disposalCommand);
                else moderation.executeAction(disposalCommand);
            }
        }

        LocalDateTime handledAt = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        int updated = reportMapper.resolvePendingCase(
                targetTypeCode,
                command.getTargetId(),
                command.getDecision().getCode(),
                command.getOperatorId(),
                remark,
                handledAt);
        if (updated != pendingIds.size()) {
            throw ContractProblemException.conflict("conflict", "举报案件状态已变化，请刷新后重试");
        }
        String outcome=unavailable?"TARGET_UNAVAILABLE":command.getDecision()==ReportStatus.NORMAL_HANDLED?"NOT_UPHELD":"TAKE_DOWN".equals(actualAction)?"UPHELD_HIDDEN":"UPHELD_RETAINED";
        facts.accept(command.getTargetType(),command.getTargetId(),pendingIds,command.getDecision()==ReportStatus.VIOLATION_HANDLED?"violation":"normal",actualAction,outcome,command.getOperatorId(),remark,handledAt);
        managementAudit.operation(java.util.UUID.randomUUID().toString(),command.getOperatorId(),"resolveAdminReportCase","REPORT_CASE",String.valueOf(command.getTargetType()+":"+command.getTargetId()),java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
        log.info("[ReportCaseDecisions.resolveCase][完成] operatorId={}, targetType={}, targetId={}, decision={}, reports={}",
                command.getOperatorId(), command.getTargetType(), command.getTargetId(),
                command.getDecision(), updated);
    }
}
