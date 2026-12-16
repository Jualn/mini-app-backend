package cn.jualn.miniapp.module.eventcontent.model;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventContentSection {
    private String sectionKey;
    private Integer contentFormat;
    private Long id;
    private String title;
    private String content;
    private Integer sortOrder;
}
