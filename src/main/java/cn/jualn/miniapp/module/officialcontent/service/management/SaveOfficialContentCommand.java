package cn.jualn.miniapp.module.officialcontent.service.management;

import cn.jualn.miniapp.module.officialcontent.model.OfficialContentCategory;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;
import java.util.List;

public record SaveOfficialContentCommand(String title, String summary, String body, String publisher,
        OfficialContentCategory category, OfficialContentStatus publishStatus,
        List<Long> imageAttachmentIds, Long videoAttachmentId) {
    public SaveOfficialContentCommand { imageAttachmentIds = List.copyOf(imageAttachmentIds); }
}
