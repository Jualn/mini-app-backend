-- Match report_resolution.remark; the reporter's own remark and content-management reasons are separate facts.
ALTER TABLE report
    MODIFY COLUMN handle_remark VARCHAR(500) NULL DEFAULT NULL COMMENT '处理备注';
