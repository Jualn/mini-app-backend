package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.governance.AdminContentAction;
import cn.jualn.miniapp.module.content.service.governance.ContentModeration;
import cn.jualn.miniapp.module.content.service.governance.ModerateContentCommand;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetail;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetails;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.report.api.ReportTargetAuthorization;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.module.report.model.ReportStatus;
import cn.jualn.miniapp.module.report.service.casework.ResolvedReportCase.TargetEffect;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        AdminContentType contentType = requireDecision(command);
        String remark = requireRemark(command.getRemark());
        moderation.lockReportTarget(contentType, command.getTargetId());
        Integer targetTypeCode = contentType.getTargetType().getCode();
        List<Long> pendingIds = reportMapper.selectPendingReportIdsForUpdate(targetTypeCode, command.getTargetId());
        if (pendingIds.isEmpty()) {
            throw ContractProblemException.conflict("conflict", "举报案件已结案");
        }
        String caseId = command.getTargetType() + ":" + command.getTargetId();
        managementAudit.confirmed(command.getOperatorId(), "resolveAdminReportCase", "REPORT_CASE", caseId);

        TargetEffect effect = disposeTarget(command, contentType, remark);
        LocalDateTime handledAt = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        int updated = reportMapper.resolvePendingCase(targetTypeCode, command.getTargetId(),
                command.getDecision().getCode(), command.getOperatorId(), remark, handledAt);
        if (updated != pendingIds.size()) {
            throw ContractProblemException.conflict("conflict", "举报案件状态已变化，请刷新后重试");
        }
        facts.accept(new ResolvedReportCase(command.getTargetType(), command.getTargetId(), pendingIds,
                command.getDecision(), effect, command.getOperatorId(), remark, handledAt));
        managementAudit.operation(UUID.randomUUID().toString(), command.getOperatorId(),
                "resolveAdminReportCase", "REPORT_CASE", caseId, LocalDateTime.now(ZoneOffset.UTC));
        log.info("[ReportCaseDecisions.resolveCase][完成] operatorId={}, targetType={}, targetId={}, decision={}, reports={}",
                command.getOperatorId(), command.getTargetType(), command.getTargetId(), command.getDecision(), updated);
    }

    private AdminContentType requireDecision(ResolveReportCommand command) {
        if (command == null || command.getOperatorId() == null) {
            throw ContractProblemException.conflict("conflict", "操作不合法");
        }
        if (!growth.require(command.getTargetType(), command.getTargetId(), command.getOperatorId(),
                "REPORT_HANDLE", "report:read", "report:handle")) {
            authorization.require(command.getOperatorId(), "REPORT", "report:handle");
        }
        if (command.getTargetId() == null || command.getDecision() == null) {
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
        return contentType;
    }

    private String requireRemark(String value) {
        int inputLength = value == null ? 0 : value.codePointCount(0, value.length());
        String remark = value == null || value.isBlank() ? null : value.trim();
        int length = remark == null ? 0 : remark.codePointCount(0, remark.length());
        if (length < ResolveReportCommand.MIN_REMARK_CODE_POINTS
                || inputLength > ResolveReportCommand.MAX_REMARK_CODE_POINTS) {
            throw ContractProblemException.conflict("conflict", ResolveReportCommand.REMARK_LENGTH_MESSAGE);
        }
        if (remark.codePoints().anyMatch(c -> Character.getType(c) == Character.SURROGATE)) {
            throw ContractProblemException.conflict("conflict", "结案备注包含无效字符");
        }
        return remark;
    }

    private TargetEffect disposeTarget(ResolveReportCommand command, AdminContentType type, String remark) {
        String action = command.getContentAction();
        boolean violation = command.getDecision() == ReportStatus.VIOLATION_HANDLED;
        if (action != null && !Set.of("NONE", "TAKE_DOWN").contains(action)) {
            throw ContractProblemException.conflict("conflict", "操作不合法");
        }
        if ("TAKE_DOWN".equals(action) && !violation) {
            throw ContractProblemException.conflict("conflict", "操作不合法");
        }
        var content = currentEvidence(type, command.getTargetId());
        boolean reportDisposal = reportTargets.mayDispose(
                command.getTargetType(), command.getTargetId(), command.getOperatorId());
        // An explicit takedown needs permission even when the content has already disappeared.
        if ("TAKE_DOWN".equals(action) && !reportDisposal) {
            moderation.authorizeDisposal(type, command.getTargetId(), command.getOperatorId());
        }
        if (content == null || "removed".equals(content.getStatus())) {
            return TargetEffect.UNAVAILABLE;
        }
        // Missing action retains legacy conditional takedown; only explicit NONE opts out.
        if (!violation || "NONE".equals(action) || !"published".equals(content.getStatus())) {
            return TargetEffect.RETAINED;
        }
        if (!reportDisposal) {
            moderation.authorizeDisposal(type, command.getTargetId(), command.getOperatorId());
        }
        var disposal = ModerateContentCommand.builder()
                .operatorId(command.getOperatorId())
                .type(type)
                .contentId(command.getTargetId())
                .action(AdminContentAction.TAKE_DOWN)
                .reason(remark)
                .build();
        if (reportDisposal) {
            moderation.executeReportTakeDown(disposal);
        } else {
            moderation.executeAction(disposal);
        }
        return TargetEffect.TAKEN_DOWN;
    }

    private AdminContentDetail currentEvidence(AdminContentType type, Long targetId) {
        try {
            return contentDetails.getContentDetailForReport(type, targetId);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() != HttpStatus.NOT_FOUND) throw failure;
            return null;
        }
    }
}
