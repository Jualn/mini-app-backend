package cn.jualn.miniapp.module.points.service.notification;

import cn.jualn.miniapp.module.points.model.application.ApplicationStatus;
import cn.jualn.miniapp.module.points.model.application.PointApplicationDetail;
import cn.jualn.miniapp.module.points.model.ledger.LedgerCorrection;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntry;
import cn.jualn.miniapp.module.points.model.ledger.LedgerEntryKind;

import cn.jualn.miniapp.config.TimeConfig;

import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import cn.jualn.miniapp.module.points.model.PointsProblems.Dependency;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.observability.ObservabilityContext;
import cn.jualn.miniapp.infrastructure.async.job.JobDefinition;
import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.infrastructure.async.job.JobService;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.api.NotifyService;

import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.points.model.PointsProblems.unavailable;

/** Accounting commits the durable intent; the owned worker writes only the local inbox. */
@Service
public class PointsResultNotifications {
    public static final String JOB="points.result-notification";
    public record Result(long applicationId,Long userId,String type,String occurrence,String personId,String bindingId,String recipientStatus,java.time.LocalDateTime reviewedAt) {
        public Result(long applicationId,Long userId,String type,String occurrence,String personId,String bindingId,String recipientStatus) {this(applicationId,userId,type,occurrence,personId,bindingId,recipientStatus,null);}
        public Result(long applicationId,long userId,String type,String occurrence) {this(applicationId,userId,type,occurrence,null,null,null);}
    }
    @org.springframework.beans.factory.annotation.Autowired
    private cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes persons;
    @org.springframework.beans.factory.annotation.Autowired
    private cn.jualn.miniapp.module.points.mapper.PointsMapper points;
    private final JobService jobs;
    private final NotifyService notifications;
    private final TransactionalAuthorization users;
    private final UserCurrentLoginAccess login;
    public PointsResultNotifications(JobService jobs,NotifyService notifications,TransactionalAuthorization users,UserCurrentLoginAccess login) {
        this.jobs=jobs;this.notifications=notifications;this.users=users;this.login=login;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void accept(PointApplicationDetail app,LedgerEntry reversal) {
        if(app==null || app.status()!=ApplicationStatus.APPROVED && app.status()!=ApplicationStatus.REJECTED || reversal!=null &&
                (reversal.kind()!=LedgerEntryKind.REVERSAL || reversal.applicationId()!=app.applicationId()
                        || reversal.applicantUserId()!=app.applicantUserId() || app.status()!=ApplicationStatus.APPROVED))
            throw new IllegalArgumentException("Points notification requires a matching terminal business fact");
        String type=reversal!=null?"POINT_GRANT_REVERSED":app.status()==ApplicationStatus.APPROVED?"POINT_APPLICATION_APPROVED":"POINT_APPLICATION_REJECTED";
        String occurrence=reversal!=null?"reversal:"+reversal.ledgerId():"application:"+app.applicationId()+":"+app.status();
        enqueue(app,type,occurrence);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void acceptCorrection(PointApplicationDetail app,LedgerCorrection correction) {
        if(app.status()!=ApplicationStatus.APPROVED || correction.applicationId()!=app.applicationId()) throw new IllegalArgumentException("Mismatched correction");
        enqueue(app,"POINT_GRANT_CORRECTED","correction:"+correction.correctionId());
    }
    private void enqueue(PointApplicationDetail app,String type,String occurrence) {
        var binding=persons.deliveryBinding(app.personId());
        if(binding==null || "VERIFICATION_REQUIRED".equals(binding.status())) throw unavailable(Dependency.NOTIFICATION_ACCEPTANCE);
        String recipient=!"ACTIVE".equals(binding.status())?"PERSON_UNAVAILABLE":binding.userId()==null?"NO_BINDING":"BOUND";
        var payload=new Result(app.applicationId(),binding.userId(),type,occurrence,app.personId(),binding.bindingId(),recipient,app.reviewedAt());
        try { jobs.create(new JobDefinition(JOB,2,ObservabilityContext.ensureOperationId(),occurrence,"point-application",
                Long.toString(app.applicationId()),payload,null,6)); }
        catch(org.springframework.dao.DataAccessException failure) { var problem=unavailable(Dependency.NOTIFICATION_ACCEPTANCE);problem.initCause(failure);throw problem; }
    }
    @Transactional(isolation=Isolation.REPEATABLE_READ)
    public void deliver(Result result,JobExecutionContext context) {
        if(context==null) throw new IllegalArgumentException("Points notification requires job ownership");
        if(result.personId()==null || result.recipientStatus()==null) throw new IllegalStateException("Points recipient binding evidence missing");
        users.begin(PersonAuthorityGate.Access.SHARED);
        context.requireOwnership();
        if(!"BOUND".equals(result.recipientStatus())) {resolve(result,result.recipientStatus());return;}
        var current=persons.deliveryBinding(result.personId());
        if(current==null || "VERIFICATION_REQUIRED".equals(current.status())) throw new IllegalStateException("Points recipient binding cannot be verified");
        if(!"ACTIVE".equals(current.status())) {resolve(result,"PERSON_UNAVAILABLE");return;}
        if(!java.util.Objects.equals(current.userId(),result.userId()) || !java.util.Objects.equals(current.bindingId(),result.bindingId())) {resolve(result,"BINDING_CHANGED");return;}
        try { login.require(result.userId()); }
        catch (ContractProblemException unavailableRecipient) {
            if(unavailableRecipient.getStatus()==HttpStatus.FORBIDDEN
                    || unavailableRecipient.getStatus()==HttpStatus.NOT_FOUND) {resolve(result,"ACCOUNT_UNAVAILABLE");return;}
            // The generic worker treats ContractProblemException as a permanent validation error.
            // Unverified account facts are an infrastructure retry, never recipient denial.
            throw new IllegalStateException("Notification recipient account cannot be verified: "
                    +unavailableRecipient.getStatus().name());
        }
        context.requireOwnership();
        var type=NotifyType.valueOf(result.type());
        if(type!=NotifyType.POINT_APPLICATION_APPROVED && type!=NotifyType.POINT_APPLICATION_REJECTED && type!=NotifyType.POINT_GRANT_REVERSED && type!=NotifyType.POINT_GRANT_CORRECTED)
            throw new IllegalArgumentException("Unknown Points result type");
        // No material, signature, reviewer note or deep link in the frozen notification.
        var snapshot=new NotificationContent.Snapshot(new NotificationContent.Presentation(type.getDesc(),"请查看积分申请与积分记录。",null,null,null),
                null,new NotificationContent.Subject("POINT_APPLICATION",Long.toString(result.applicationId())),null);
        notifications.processNotificationPayload(NotifyPayload.builder().receiverId(result.userId()).type(type)
                .title(type.getDesc()).content("请查看积分申请与积分记录。").sourceKey("points:"+result.occurrence())
                .snapshot(snapshot).contentData((type==NotifyType.POINT_APPLICATION_APPROVED || type==NotifyType.POINT_APPLICATION_REJECTED) && result.reviewedAt()!=null
                        ? new cn.jualn.miniapp.module.notify.payload.data.AuditResultNoticeData("积分申请",type==NotifyType.POINT_APPLICATION_APPROVED?"已通过":"未通过","",
                                result.reviewedAt().atZone(java.time.ZoneOffset.UTC).withZoneSameInstant(TimeConfig.BUSINESS_ZONE).toLocalDateTime()) : null)
                .recipientPersonId(result.personId()).recipientBindingId(result.bindingId()).build());
        resolve(result,"INBOX_ACCEPTED");
    }
    private void resolve(Result result,String outcome) {
        points.notificationResolution(result.occurrence(),outcome,java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
    }
}
