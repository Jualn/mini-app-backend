package cn.jualn.miniapp.module.notify.service.inbox;

import cn.jualn.miniapp.module.notify.model.NotifyType;
import lombok.Data;

@Data
public class LegacyInboxQuery {

	private Long lastId;

	private Integer pageSize;

	private NotifyType type;

	private Integer isRead;
}