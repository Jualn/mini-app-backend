package cn.jualn.miniapp.module.audit.api;

/** Submit a reserved media audit. A trace confirms submission, not approval. */
public interface MediaAuditChecks {
    AuditCheckResult doMediaCheck(CheckMediaCommand command);
}
