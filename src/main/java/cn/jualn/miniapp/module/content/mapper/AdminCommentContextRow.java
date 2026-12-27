package cn.jualn.miniapp.module.content.mapper;

import lombok.Data;

/** Page-bounded optional relation facts, not a second content authorization surface. */
@Data
public class AdminCommentContextRow {
    private Long commentId;
    private String targetKind;
    private String level;
    private Long targetId;
    private String targetTitle;
    private String targetContentPreview;
    private Long parentCommentId;
    private String parentContentPreview;
    private String parentAuthorName;
}
