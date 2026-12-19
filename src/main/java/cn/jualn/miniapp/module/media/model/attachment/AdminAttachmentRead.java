package cn.jualn.miniapp.module.media.model.attachment;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.common.web.AdminQuery;

public record AdminAttachmentRead(Long attachmentId, String status, AttachmentMetadata attachment,
                                    AdminQuery.Problem problem) {}
