package cn.jualn.miniapp.module.audit.mapper;

import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

public interface ContentAuditLogMapper extends BaseMapper<ContentAuditLog> {
    @Select("""
            SELECT wx_trace_id, final_result
              FROM content_audit_log
             WHERE id = #{id} AND audit_source = 1 AND target_type = #{scene} AND target_id = #{target}
            """)
    ContentAuditLog selectWechatReservation(@Param("id") long id, @Param("scene") int scene,
                                             @Param("target") long target);

    // The provider trace has no uniqueness constraint. Two candidates already make routing ambiguous.
    @Select("""
            SELECT id, target_type, target_id, wx_trace_id, final_result
              FROM content_audit_log
             WHERE audit_source = 1 AND wx_trace_id = #{traceId}
             LIMIT 2
            """)
    List<ContentAuditLog> selectWechatTraceCandidates(@Param("traceId") String traceId);

    List<ContentAuditLog> selectPublicationAuditStates(@Param("ids") List<Long> ids);

    List<AdminReviewRow> selectAdminReviewPage(
            @Param("keyword") String keyword,
            @Param("keywordId") Long keywordId,
            @Param("targetType") Integer targetType,
            @Param("tab") String tab,
            @Param("sort") String sort,
            @Param("cursorSubmittedAt") LocalDateTime cursorSubmittedAt,
            @Param("cursorTaskId") Long cursorTaskId,
            @Param("limit") Integer limit,
            @Param("namespaces") List<String> namespaces);
    List<AdminReviewRow> selectGrowthReviewPage(
            @Param("keyword") String keyword,
            @Param("keywordId") Long keywordId,
            @Param("targetType") Integer targetType,
            @Param("tab") String tab,
            @Param("sort") String sort,
            @Param("cursorSubmittedAt") LocalDateTime cursorSubmittedAt,
            @Param("cursorTaskId") Long cursorTaskId,
            @Param("limit") Integer limit,
            @Param("namespaces") List<String> namespaces,@Param("growthType") String growthType,@Param("growthOrganizationId") String growthOrganizationId,@Param("growthOrganizations") List<String> growthOrganizations);

    long countAdminReviews(
            @Param("keyword") String keyword,
            @Param("keywordId") Long keywordId,
            @Param("targetType") Integer targetType,
            @Param("tab") String tab,
            @Param("namespaces") List<String> namespaces);
    long countGrowthReviews(
            @Param("keyword") String keyword,
            @Param("keywordId") Long keywordId,
            @Param("targetType") Integer targetType,
            @Param("tab") String tab,
            @Param("namespaces") List<String> namespaces,@Param("growthType") String growthType,@Param("growthOrganizationId") String growthOrganizationId,@Param("growthOrganizations") List<String> growthOrganizations);

    AdminReviewSummaryRow selectGrowthReviewSummary(@Param("namespaces") List<String> namespaces,@Param("growthType") String growthType,@Param("growthOrganizationId") String growthOrganizationId,@Param("growthOrganizations") List<String> growthOrganizations);
    AdminReviewSummaryRow selectAdminReviewSummary();
    AdminReviewSummaryRow selectScopedReviewSummary(@Param("namespaces") List<String> namespaces);

    AdminReviewRow selectAdminReviewDetail(@Param("taskId") Long taskId);

    String selectReviewNamespace(@Param("taskId") Long taskId);

    List<ContentAuditLog> selectAdminReviewHistory(
            @Param("targetType") Integer targetType,
            @Param("targetId") Long targetId);

    ContentAuditLog selectRiskTaskForUpdate(@Param("taskId") Long taskId);

    Long selectRepresentativeRiskTaskId(
            @Param("targetType") Integer targetType,
            @Param("targetId") Long targetId);

    long countPendingAutomaticAudits(
            @Param("targetType") Integer targetType,
            @Param("targetId") Long targetId);

    long countManualDecisions(
            @Param("targetType") Integer targetType,
            @Param("targetId") Long targetId);

    ContentAuditLog selectManualDecisionByIdempotencyKey(
            @Param("idempotencyKey") String idempotencyKey);
}
