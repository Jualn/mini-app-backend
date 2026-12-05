package cn.jualn.miniapp.module.activity.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("activity")
public class Activity {
    private Boolean allowRegistrationAfterStart;

    private Long deletedBy;
    private String lastPublicSummary;
    private String frozenFormFields;
    private Long contractVersion;
    private Integer lifecycleStatus;
    private String formVersion;
    private String audienceDepartmentIds;
    private String contactsJson;
    private String formSchema;
    private java.time.LocalDateTime cancelledAt;
    private String cancelReason;

    private Integer publishStatus;

    private String summary;
    private String audienceSummary;
    private Integer registrationMode;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @lombok.ToString.Exclude
    private String registrationAudience;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Long registrationPolicyVersion;
    private Integer participantMode;
    private Integer capacityUnit;
    private Integer capacity;
    private Long coverAttachmentId;


    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String title;

    private String location;

    private Integer category;

    private String organizer;


    private Integer commentCount;

    private Integer likeCount;

    private Integer viewCount;

    private LocalDateTime publishedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private LocalDateTime deletedAt;

}
