package cn.jualn.miniapp.module.audit.model;

import lombok.Data;

/** Stored in snapshot_attachments. Keep the historical field names and value types. */
@Data
public class ReviewAttachment {
    private Long id;
    private String type;
    private String name;
    private String url;
}
