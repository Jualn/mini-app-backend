package cn.jualn.miniapp.module.eventcontent.model;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventParticipationAction {
    private String actionKey;
    private Long id;
    private Integer actionType;
    private String label;
    private String description;
    private String targetValue;
    private Long attachmentId;
    private String attachmentObjectKey;
    private Boolean isRequired;
    private Integer sortOrder;
}
