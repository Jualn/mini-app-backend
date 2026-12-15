package cn.jualn.miniapp.module.learningtask.web.assignment;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MyAssignmentPageResponse(List<MyAssignmentResponse> items, String nextCursor) {
}
