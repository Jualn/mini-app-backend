package cn.jualn.miniapp.module.comment.service.community;

import cn.jualn.miniapp.common.pagination.QueryBoundCursor;

/** Both personal entries and thread replies carry a positive comment ID in their own cursor context. */
final class CommentPosition {
    private CommentPosition() { }

    static Long parseId(String value) {
        if (value == null) return null;
        try {
            long id = Long.parseLong(value);
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // Non-numeric and non-positive positions have the same invalid cursor response.
        }
        throw QueryBoundCursor.invalid();
    }
}
