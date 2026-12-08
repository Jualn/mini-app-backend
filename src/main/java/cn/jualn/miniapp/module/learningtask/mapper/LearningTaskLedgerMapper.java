package cn.jualn.miniapp.module.learningtask.mapper;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface LearningTaskLedgerMapper {
    @org.apache.ibatis.annotations.Select("""
            SELECT EXISTS(SELECT 1 FROM learning_task_assignment WHERE task_id = #{taskId}
                AND (confirmed_at IS NOT NULL OR first_submitted_at IS NOT NULL OR completed_at IS NOT NULL))
            """)
    boolean hasParticipation(long taskId);

    record CreditPreview(String id, long taskId, long actorUserId, long taskVersion, String assignmentFingerprint,
                         java.time.LocalDateTime expiresAt, String representation) {}

    @org.apache.ibatis.annotations.Insert("""
            INSERT INTO learning_task_credit_preview (id, task_id, actor_user_id, task_version, assignment_fingerprint, expires_at, representation)
            VALUES (#{id}, #{taskId}, #{actorUserId}, #{taskVersion}, #{assignmentFingerprint}, #{expiresAt}, #{representation})
            """)
    void saveCreditPreview(CreditPreview preview);

    @org.apache.ibatis.annotations.Select("""
            SELECT id, task_id, actor_user_id, task_version, assignment_fingerprint, expires_at, representation
            FROM learning_task_credit_preview WHERE id = #{id} FOR UPDATE
            """)
    CreditPreview creditPreview(String id);

    @org.apache.ibatis.annotations.Insert("""
            INSERT INTO learning_task_review_correction (id, assignment_id, submission_id, decided_at, representation)
            VALUES (#{id}, #{assignment}, #{submission}, #{at}, #{body})
            """)
    void reviewCorrection(@org.apache.ibatis.annotations.Param("id") String id,
                          @org.apache.ibatis.annotations.Param("assignment") long assignment,
                          @org.apache.ibatis.annotations.Param("submission") long submission,
                          @org.apache.ibatis.annotations.Param("at") java.time.LocalDateTime at,
                          @org.apache.ibatis.annotations.Param("body") String body);

    @Getter @Setter
    class Request {
        private String actorScope, operation, requestKey, fingerprint, result,contractRevision;
        private long targetId;
        private LocalDateTime createdAt;
    }
    int claim(Request request);
    Request lockRequest(Request request);
    Request findRequest(Request request);
    String previewReceipt(@Param("actorScope") String actorScope,@Param("task") long task,@Param("preview") long preview);
    int finish(Request request);
    List<LearningAssignment> assignments(@Param("taskId") long taskId);
    List<LearningSubmission> history(@Param("assignmentId") long assignmentId);
    int audit(@Param("taskId") long taskId, @Param("assignmentId") Long assignmentId,
              @Param("actor") long actor, @Param("operation") String operation, @Param("reason") String reason,
              @Param("before") String before, @Param("after") String after, @Param("exceptional") boolean exceptional,
              @Param("now") LocalDateTime now);
}
