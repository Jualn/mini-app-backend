package cn.jualn.miniapp.module.officialcontent.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OfficialContentDetailResponse(String id, String title, String summary, String body,
        String publisher, String category, String publishStatus, String publishedAt, List<Media> images, Media video) {
    public record Media(String attachmentId, String kind, String name, String url) {}
}
