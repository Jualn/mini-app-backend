package cn.jualn.miniapp.module.notify.service.inbox;

import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.notify.entity.Notification;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface LegacyInboxMapping {

	List<LegacyNotificationItem> toInboxItems(List<Notification> entity);

    @Mapping(target = "isRead", expression = "java(entity.getReadAt() != null)")
    LegacyNotificationItem toInboxItem(Notification entity);

	default TargetType resolveTargetType(Integer targetType) {
		return TargetType.fromCode(targetType);
	}

	default NotifyType resolveNotifyType(Integer notifyType) {
        NotifyType known = NotifyType.fromCode(notifyType);
        return known == null ? null : known.legacyRepresentation();
	}

	default Boolean resolveBoolean(Integer booleanValue) {
		return booleanValue != null && booleanValue.equals(1);
	}
}
