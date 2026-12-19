package cn.jualn.miniapp.module.officialcontent.web;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentDetail;
import cn.jualn.miniapp.module.officialcontent.service.query.OfficialContentPage;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

@Component
public class OfficialContentConverter {
    public OfficialContentDetailResponse detail(OfficialContentDetail value) {
        return new OfficialContentDetailResponse(value.id().toString(), value.title(), value.summary(), value.body(),
                value.publisher(), value.category(), value.publishStatus(), publishedAt(value.publishedAt()),
                value.images().stream().map(v -> media(v, "IMAGE")).toList(),
                value.video() == null ? null : media(value.video(), "VIDEO"));
    }

    public OfficialContentPageResponse page(OfficialContentPage page) {
        var items = page.items().stream().map(v -> new OfficialContentPageResponse.Summary(v.id().toString(),
                v.title(), v.summary(), v.publisher(), v.category(), v.publishStatus(), publishedAt(v.publishedAt())))
                .toList();
        return new OfficialContentPageResponse(items, page.hasMore(), page.nextCursor());
    }

    private String publishedAt(LocalDateTime value) {
        return value == null ? null : value.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime().toString();
    }

    private OfficialContentDetailResponse.Media media(AttachmentMetadata value, String kind) {
        return new OfficialContentDetailResponse.Media(value.getId().toString(), kind, value.getOriginalName(), value.getUrl());
    }
}
