package cn.jualn.miniapp.module.media.model.attachment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttachmentSummary {

    private Long id;

    private Long targetId;

    private String url;

    private Integer sortOrder;
}
