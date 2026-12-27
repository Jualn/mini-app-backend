package cn.jualn.miniapp.module.learningtask.service.assignment;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper;
import cn.jualn.miniapp.module.learningtask.model.AssignmentContext;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

@Service
@Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class LearningAssignmentQueries {
    private final LearningAssignmentReads tasks;
    private final TaskAuthority authority;
    private final LearningTaskSliceMapper mapper;
    private final LearningTaskLedgerMapper ledger;
    private final LearningTaskQueries catalog;
    private final LearningTaskRecipientDisplays recipientDisplays;
    private final Clock clock;
    public LearningAssignmentQueries(LearningAssignmentReads tasks,TaskAuthority authority,LearningTaskSliceMapper mapper,
            LearningTaskLedgerMapper ledger,LearningTaskQueries catalog,LearningTaskRecipientDisplays recipientDisplays,
            Clock clock) {
        this.tasks=tasks; this.authority=authority; this.mapper=mapper; this.ledger=ledger; this.catalog=catalog;
        this.recipientDisplays=recipientDisplays; this.clock=clock;
    }
    public long ownTask(long assignment) {
        this.authority.authorize(TaskAction.MY_READ,null,null);
        Long task=mapper.assignmentTask(assignment);if(task==null) throw missing();tasks.mine(task,assignment);return task;
    }
    public MyAssignments mine(String cursor,int size,String progress) {
        long user=this.authority.authorize(TaskAction.MY_READ,null,null);
        LocalDateTime before=null; Long beforeId=null;
        if(cursor!=null) {
            try {
                if(cursor.length()>1024) { throw new IllegalArgumentException(); }
                String[] parts=new String(Base64.getUrlDecoder().decode(cursor),StandardCharsets.UTF_8).split("\\|",-1);
                if(parts.length!=6 || !parts[0].equals("1") || Long.parseLong(parts[1])!=user
                        || !parts[2].equals(progress==null?"":progress) || Integer.parseInt(parts[3])!=size) { throw new IllegalArgumentException(); }
                before=LocalDateTime.parse(parts[4]); beforeId=Long.parseLong(parts[5]);
                if(beforeId<=0) { throw new IllegalArgumentException(); }
            } catch(IllegalArgumentException | java.time.DateTimeException failure) { throw invalidCursor(); }
        }
        var rows=mapper.mine(user,progress,before,beforeId,size+1);
        var selected=rows.stream().limit(size).toList();
        var items=selected.stream().map(a -> tasks.mine(a.getTaskId(),a.getId())).toList();
        String next=null;
        if(rows.size()>size) {
            var last=selected.get(selected.size()-1);
            next=Base64.getUrlEncoder().withoutPadding().encodeToString(("1|"+user+"|"+(progress==null?"":progress)+"|"+size+"|"+
                    last.getAssignedAt()+"|"+last.getId()).getBytes(StandardCharsets.UTF_8));
        }
        return new MyAssignments(items,next);
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AssignmentPage assignments(long task,int page,int size,String allocation,String progress,Long user) {
        return assignments(task,page,size,allocation,progress,user,null);
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public AssignmentPage assignments(long task,int page,int size,String allocation,String progress,Long user,String keyword) {
        long actor=this.authority.authorize(TaskAction.READ,task,null);
        catalog.get(task);
        var search=keyword == null ? null : recipientDisplays.search(actor,task,keyword);
        long offset=((long)page-1)*size;
        var ids=search == null ? mapper.page(task,allocation,progress,user,offset,size)
                : mapper.searchPage(task,allocation,progress,user,search,offset,size);
        var assignments=ids.stream()
                .map(id -> tasks.adminAssignment(task,id).assignment()).toList();
        var displays=recipientDisplays.assignments(actor,task,assignments.stream().map(AssignmentDetail::subject).toList());
        var items=assignments.stream().map(assignment -> new AssignmentRow(assignment,displays.get(assignment.subject().key()))).toList();
        if (search != null && items.stream().anyMatch(row -> row.recipientDisplay() == null)) {
            // A discrepancy in the positive search projection must not leak an undisclosed subject.
            throw cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable(
                    cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency.PERSON_RESOLVER);
        }
        int total=search == null ? mapper.count(task,allocation,progress,user)
                : mapper.searchCount(task,allocation,progress,user,search);
        return new AssignmentPage(items,page,size,total);
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public TaskStatistics statistics(long task) {
        this.authority.authorize(TaskAction.STATISTICS,task,null);
        var t=catalog.get(task);
        LocalDateTime now=LocalDateTime.ofInstant(clock.instant(),TimeConfig.BUSINESS_ZONE);
        int active=0,completed=0,notStarted=0,pending=0,rejected=0,overdue=0,onTime=0,historicalCompleted=0,revoked=0;
        var all=ledger.assignments(task);
        for(var a:all) {
            if("COMPLETED".equals(a.getProgress())) { historicalCompleted++; }
            if(!"ACTIVE".equals(a.getAllocationStatus())) { revoked++; continue; }
            active++;
            switch(a.getProgress()) {
                case "COMPLETED" -> completed++;
                case "NOT_STARTED" -> notStarted++;
                case "PENDING_REVIEW" -> pending++;
                case "REJECTED" -> rejected++;
                default -> throw new IllegalStateException("Unknown assignment progress");
            }
            if(Boolean.TRUE.equals(a.getOnTimeFirstSubmission())) { onTime++; }
            if(t.status()!=TaskStatus.CANCELLED && ("NOT_STARTED".equals(a.getProgress()) && !now.isBefore(a.effectiveFirstDeadline(t.firstDeadline()))
                    || "REJECTED".equals(a.getProgress()) && a.getSupplementDeadline()!=null && !now.isBefore(a.getSupplementDeadline()))) { overdue++; }
        }
        return new TaskStatistics(active,completed,notStarted,pending,rejected,overdue,onTime,mapper.submissions(task,false),
                mapper.submissions(task,true),all.size(),revoked,historicalCompleted,now,active==0?null:((double)completed/active));
    }
    private ContractProblemException invalidCursor() {
        return new ContractProblemException(org.springframework.http.HttpStatus.BAD_REQUEST,"/problems/invalid-cursor","Cursor does not match current user and query");
    }

    public record MyAssignments(List<AssignmentContext> items, String nextCursor) {}
    public record AssignmentRow(AssignmentDetail assignment, LearningTaskRecipientOptions.Display recipientDisplay) {}
    public record AssignmentPage(List<AssignmentRow> items, int page, int pageSize, int totalItems) {}

    public record TaskStatistics(int activeAssignments, int completed, int notStarted, int pendingReview,
                                 int rejected, int overdue, int onTimeFirstSubmissions, int submissionCount,
                                 int resubmissionCount, int historicalAssignments, int revokedAssignments,
                                 int historicalCompleted, LocalDateTime asOf, Double completionRate) {}
}
