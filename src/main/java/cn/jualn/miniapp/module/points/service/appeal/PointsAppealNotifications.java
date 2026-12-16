package cn.jualn.miniapp.module.points.service.appeal;

import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.observability.ObservabilityContext;
import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.infrastructure.async.job.JobDefinition;
import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.infrastructure.async.job.JobHandler;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.model.NotificationChannel;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.api.NotificationCreator;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.PointsAssessmentMapper;
import cn.jualn.miniapp.module.points.mapper.PointsAssessmentMapper.Appeal;
import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.POINTS_ASSESSMENT_MANAGE;
import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.POINTS_NOTICE_PUBLISH;

@Service
@RequiredArgsConstructor
public class PointsAppealNotifications {
    static final String JOB = "points.appeal-notification";

    record Recipient(String key, String appeal, long version, long user, String binding, LocalDateTime decidedAt) {}

    private final PointsAssessmentMapper db;
    private final JobService jobs;
    private final PersonBusinessScopes people;
    private final TransactionalAuthorization transactions;
    private final ServiceHoursAuthorization authorization;
    private final UserCurrentLoginAccess accounts;
    private final NotificationCreator notifications;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Appeal appeal, LocalDateTime decidedAt) {
        long version = appeal.version();
        var prefix = "points-appeal:" + appeal.id() + ":" + version + ":";
        var binding = people.deliveryBinding(appeal.person());
        if (binding == null || !"ACTIVE".equals(binding.status()) || binding.userId() == null || binding.bindingId() == null) {
            db.planNotification(prefix + "person",appeal.id(),version,null,"NO_BINDING");
        } else {
            schedule(new Recipient(prefix + "person",appeal.id(),version,binding.userId(),binding.bindingId(),decidedAt));
        }
        for (long actor : db.affectedHandlers(appeal.id())) {
            if (people.historicallyBound(appeal.person(),actor)) continue;
            schedule(new Recipient(prefix + "handler:" + actor,appeal.id(),version,actor,null,decidedAt));
        }
    }

    private void schedule(Recipient recipient) {
        db.planNotification(recipient.key(),recipient.appeal(),recipient.version(),recipient.user(),"PENDING");
        jobs.create(new JobDefinition(JOB,1,ObservabilityContext.ensureOperationId(),recipient.key(),
                "points-appeal",recipient.appeal(),recipient,null,6));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deliver(Recipient recipient, JobExecutionContext context) {
        transactions.begin(PersonAuthorityGate.Access.SHARED);
        context.requireOwnership();
        var outcome = db.notificationOutcome(recipient.key());
        if (outcome == null) throw new IllegalStateException("Missing appeal notification plan");
        if (!"PENDING".equals(outcome)) return;
        var appeal = db.appeal(recipient.appeal(),false);
        if (appeal == null || appeal.version()!=recipient.version() || !Set.of("CONFIRMED","UPHELD").contains(appeal.status()))
            throw new IllegalStateException("Missing terminal appeal decision");
        boolean personal = recipient.binding()!=null;
        if (personal) {
            var current = people.deliveryBinding(appeal.person());
            if (current == null || !"ACTIVE".equals(current.status()) || !Objects.equals(current.userId(),recipient.user())
                    || !recipient.binding().equals(current.bindingId())) {
                finish(recipient,"BINDING_CHANGED",null);
                return;
            }
        }
        try {
            accounts.require(recipient.user());
        } catch (ContractProblemException e) {
            if (e.getStatus()!=HttpStatus.NOT_FOUND && e.getStatus()!=HttpStatus.FORBIDDEN) throw e;
            finish(recipient,"ACCOUNT_UNAVAILABLE",null);
            return;
        }
        if (!personal) {
            var decision = transactions.currentNow(recipient.user());
            if (!decision.accountEligible() || people.historicallyBound(appeal.person(),recipient.user())
                    || !authorization.availableScope(decision,POINTS_ASSESSMENT_MANAGE,POINTS_NOTICE_PUBLISH)
                            .includes(appeal.organization())) {
                finish(recipient,"NOT_AUTHORIZED",null);
                return;
            }
        }
        var type = personal ? NotifyType.POINTS_APPEAL_DECIDED : NotifyType.POINTS_ASSESSMENT_APPEAL_DECIDED;
        var text = personal
                ? ("UPHELD".equals(appeal.status()) ? "你的积分异议已处理，维持原结果。" : "你的积分异议已确认。")
                    + "请在我的积分异议中查看详情。"
                : "相关积分异议已处理，请在考核管理中核对最新结果。";
        var snapshot = new NotificationContent.Snapshot(
                new NotificationContent.Presentation(type.getDesc(),text,null,null,null),null,
                personal ? new NotificationContent.Subject("POINTS_APPEAL",appeal.id()) : null,null);
        var result = notifications.create(NotifyPayload.builder()
                .receiverId(recipient.user()).type(type).title(type.getDesc()).content(text)
                .sourceKey(recipient.key()).snapshot(snapshot).allowedChannels(Set.of(NotificationChannel.IN_APP))
                .recipientPersonId(personal ? appeal.person() : null).recipientBindingId(recipient.binding())
                .occurredAt(PlatformTime.fromUtc(recipient.decidedAt())).build());
        finish(recipient,result.outcome().name(),result.notificationId());
    }

    private void finish(Recipient recipient, String outcome, Long notification) {
        if (db.finishNotification(recipient.key(),outcome,notification)!=1)
            throw new IllegalStateException("Appeal notification outcome lost");
    }
}

@Component
@RequiredArgsConstructor
class PointsAppealNotificationHandler implements JobHandler<PointsAppealNotifications.Recipient> {
    private final PointsAppealNotifications notifications;

    @Override public String jobType() { return PointsAppealNotifications.JOB; }
    @Override public int schemaVersion() { return 1; }
    @Override public Class<PointsAppealNotifications.Recipient> payloadType() { return PointsAppealNotifications.Recipient.class; }

    @Override public void handle(PointsAppealNotifications.Recipient recipient) {
        throw new IllegalStateException("Appeal notification requires owned job execution");
    }

    @Override public void handle(PointsAppealNotifications.Recipient recipient, JobExecutionContext context) {
        context.prepareBatch();
        notifications.deliver(recipient,context);
    }
}
