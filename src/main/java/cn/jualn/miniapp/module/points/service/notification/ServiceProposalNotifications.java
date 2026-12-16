package cn.jualn.miniapp.module.points.service.notification;

import cn.jualn.miniapp.config.TimeConfig;
import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.observability.ObservabilityContext;
import cn.jualn.miniapp.infrastructure.async.job.JobDefinition;
import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.infrastructure.async.job.JobHandler;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
@RequiredArgsConstructor
public class ServiceProposalNotifications {
    static final String JOB = "points.service-proposal-notification";
    record Result(String proposal, String person, Long user, String binding, String status, LocalDateTime decidedAt, boolean competition) {}

    private final JobService jobs;
    private final ServiceHoursMapper store;
    private final cn.jualn.miniapp.module.points.mapper.CompetitionMapper competitions;
    private final PersonBusinessScopes people;
    private final TransactionalAuthorization transactions;
    private final UserCurrentLoginAccess accounts;
    private final NotifyService notifications;

    public void enqueue(String proposal, String person, String status, LocalDateTime decidedAt) {
        enqueue(proposal, person, status, decidedAt, false);
    }

    public void enqueueCompetition(String claim, String person, String status, LocalDateTime decidedAt) {
        enqueue(claim, person, status, decidedAt, true);
    }

    private void enqueue(String proposal, String person, String status, LocalDateTime decidedAt, boolean competition) {
        var binding = people.deliveryBinding(person);
        var result = new Result(proposal, person, binding == null ? null : binding.userId(),
                binding == null ? null : binding.bindingId(), status, decidedAt, competition);
        String kind = competition ? "competition-claim" : "service-proposal";
        jobs.create(new JobDefinition(JOB, 1, ObservabilityContext.ensureOperationId(),
                (competition ? kind + ":" : "") + proposal + ":" + status, kind, proposal, result, null, 6));
    }

    @Transactional
    public void deliver(Result result, JobExecutionContext context) {
        transactions.begin(PersonAuthorityGate.Access.SHARED);
        context.requireOwnership();
        if (result.user() == null) {
            mark(result, "NO_BINDING");
            return;
        }
        var binding = people.deliveryBinding(result.person());
        if (binding == null || !"ACTIVE".equals(binding.status()) || !Objects.equals(result.user(), binding.userId())
                || !Objects.equals(result.binding(), binding.bindingId())) {
            mark(result, "BINDING_CHANGED");
            return;
        }
        try {
            accounts.require(result.user());
        } catch (ContractProblemException failure) {
            if (failure.getStatus() != HttpStatus.FORBIDDEN && failure.getStatus() != HttpStatus.NOT_FOUND)
                throw new IllegalStateException("Service proposal notification recipient could not be verified", failure);
            mark(result, "ACCOUNT_UNAVAILABLE");
            return;
        }
        boolean approved = "APPROVED".equals(result.status());
        NotifyType type = result.competition()
                ? (approved ? NotifyType.COMPETITION_CLAIM_APPROVED : NotifyType.COMPETITION_CLAIM_REJECTED)
                : (approved ? NotifyType.SERVICE_PROPOSAL_APPROVED : NotifyType.SERVICE_PROPOSAL_REJECTED);
        String title = result.competition() ? "竞赛申报" : "服务时长提议";
        String content = "请查看" + title + "的处理结果。";
        String kind = result.competition() ? "competition-claim" : "service-proposal";
        String subject = result.competition() ? "COMPETITION_CLAIM" : "SERVICE_PROPOSAL";
        var snapshot = new NotificationContent.Snapshot(
                new NotificationContent.Presentation(type.getDesc(), content, null, null, null),
                null, new NotificationContent.Subject(subject, result.proposal()), null);
        notifications.processNotificationPayload(NotifyPayload.builder().receiverId(result.user()).type(type)
                .title(type.getDesc()).content(content).sourceKey(kind + ":" + result.proposal() + ":" + result.status())
                .snapshot(snapshot).recipientPersonId(result.person()).recipientBindingId(result.binding())
                .contentData(new cn.jualn.miniapp.module.notify.payload.data.AuditResultNoticeData(
                        title, approved ? "已通过" : "未通过", "",
                        result.decidedAt().atOffset(ZoneOffset.UTC)
                                .atZoneSameInstant(TimeConfig.BUSINESS_ZONE).toLocalDateTime())).build());
        mark(result, "INBOX_ACCEPTED");
    }

    private void mark(Result result, String status) {
        if (result.competition()) competitions.notice(result.proposal(), status);
        else store.proposalNotification(result.proposal(), status);
    }
}

@Component
@RequiredArgsConstructor
class ServiceProposalNotificationHandler implements JobHandler<ServiceProposalNotifications.Result> {
    private final ServiceProposalNotifications notifications;

    @Override public String jobType() { return ServiceProposalNotifications.JOB; }
    @Override public int schemaVersion() { return 1; }
    @Override public Class<ServiceProposalNotifications.Result> payloadType() { return ServiceProposalNotifications.Result.class; }

    @Override
    public void handle(ServiceProposalNotifications.Result result) {
        throw new IllegalStateException("Service proposal notification requires owned job execution");
    }

    @Override
    public void handle(ServiceProposalNotifications.Result result, JobExecutionContext context) {
        context.prepareBatch();
        notifications.deliver(result, context);
    }
}
