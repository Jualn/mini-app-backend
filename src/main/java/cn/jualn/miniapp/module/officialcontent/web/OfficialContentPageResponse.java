package cn.jualn.miniapp.module.officialcontent.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OfficialContentPageResponse(List<Summary> items, boolean hasMore, String nextCursor) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Summary(String id, String title, String summary, String publisher, String category,
            String publishStatus, String publishedAt) {}
}
