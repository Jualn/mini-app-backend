package cn.jualn.miniapp.module.comment.service.community;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Personal comments use an opaque actor/filter-bound cursor, unlike numeric thread pages. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonalCommentPage(List<PersonalComment> items, boolean hasMore, String nextCursor) {}
