package cn.jualn.miniapp.module.publicevent.mapper;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Database projection for one eligible homepage reminder. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HomePublicMatterReminderRow {
    private Long publicMatterId;
    private String name;
    private Long timeNodeId;
    private String nodeName;
    private LocalDateTime reminderAt;
    private String source;
}
