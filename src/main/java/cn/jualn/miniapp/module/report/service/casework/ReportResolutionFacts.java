package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.model.NotificationContent.Presentation;
import cn.jualn.miniapp.module.notify.model.NotificationContent.Snapshot;
import cn.jualn.miniapp.module.notify.model.NotificationContent.Target;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.report.entity.ReportResolution;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.module.report.mapper.ReportResolutionMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Fixed coverage, per-report outcome and inbox acceptance share the case owner's transaction. */
@Service
@RequiredArgsConstructor
public class ReportResolutionFacts {
    private final ReportResolutionMapper resolutions;
    private final ReportMapper reports;
    private final NotifyService notifications;
    private final ObjectMapper json;

    @Transactional(propagation=Propagation.MANDATORY)
    public void accept(ResolvedReportCase resolution) {
        resolutions.outcome(resolution.reportIds(), resolution.outcome());
        var fact = new ReportResolution();
        fact.setTargetType(resolution.targetType());
        fact.setTargetId(resolution.targetId());
        fact.setDecision(resolution.decisionCode());
        fact.setContentAction(resolution.contentAction());
        fact.setOutcome(resolution.outcome());
        fact.setHandlerId(resolution.handlerId());
        fact.setRemark(resolution.remark());
        fact.setHandledAt(resolution.handledAt());
        try {
            fact.setReportIds(json.writeValueAsString(resolution.reportIds().stream().map(String::valueOf).toList()));
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException(failure);
        }
        resolutions.insert(fact);
        for (long id : resolution.reportIds()) {
            notifyReporter(id, fact.getId());
        }
    }

    private void notifyReporter(long id, Long resolutionId) {
        var report = reports.selectById(id);
        String title = "举报处理结果";
        String body = "您的举报已有处理结果，请查看本人举报记录。";
        var target = new Target("MY_REPORT_DETAIL", null, null, null, null, null, null, null, Long.toString(id));
        notifications.processNotificationPayload(NotifyPayload.builder()
                .receiverId(report.getReporterId())
                .type(NotifyType.POST_REPORT_RESOLVED)
                .sourceKey("report:" + id + ":resolution:" + resolutionId)
                .title(title)
                .content(body)
                .snapshot(new Snapshot(new Presentation(title, body, null, null, null), null, null, target))
                .build());
    }

    public List<ResolutionHistoryEntry> history(String type, long id) {
        return resolutions.history(type, id).stream().map(row -> {
            try {
                var ids = json.readValue(row.reportIds(), new TypeReference<List<String>>() {});
                return new ResolutionHistoryEntry(row.id(), row.handlerId(), row.handledAt(), row.decision(),
                        row.contentAction(), row.outcome(), row.remark(), ids);
            } catch (JsonProcessingException failure) {
                throw new IllegalStateException(failure);
            }
        }).toList();
    }
}
