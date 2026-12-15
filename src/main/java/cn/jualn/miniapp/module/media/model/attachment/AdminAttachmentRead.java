package cn.jualn.miniapp.module.media.model.attachment;

import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import cn.jualn.miniapp.common.web.AdminQuery;

public record AdminAttachmentRead(Long attachmentId, String status, MediaAttachmentBO attachment,
                                    AdminQuery.Problem problem) {}
