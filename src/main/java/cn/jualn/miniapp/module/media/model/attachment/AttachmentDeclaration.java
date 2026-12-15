package cn.jualn.miniapp.module.media.model.attachment;

import cn.jualn.miniapp.module.media.enums.MediaType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttachmentDeclaration {

    private MediaType type;
    private String objectKey;
    private String url;
    private String originalName;
    private Integer sortOrder;
}
