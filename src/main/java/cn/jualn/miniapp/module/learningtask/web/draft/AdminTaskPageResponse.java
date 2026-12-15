package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.module.learningtask.web.LearningTaskCounterSerializer;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.util.List;

/**
 * Canonical wire types: explicit string IDs, numeric counters, RFC3339 strings, absent optional fields.
 */

public record AdminTaskPageResponse(List<AdminTaskResponse> items, int page, int pageSize,
                   @JsonSerialize(using = LearningTaskCounterSerializer.class) long totalItems) {
}
