package cn.jualn.miniapp.module.officialcontent.service.query;

import java.time.LocalDateTime;
import java.util.List;

/** The list projection never reads a body or resolves attachments. */
public record OfficialContentPage(List<Summary> items, boolean hasMore, String nextCursor) {
    public record Summary(Long id, String title, String summary, String publisher,
            String category, String publishStatus, LocalDateTime publishedAt) {}
}
