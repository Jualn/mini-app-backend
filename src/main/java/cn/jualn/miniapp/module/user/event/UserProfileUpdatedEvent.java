package cn.jualn.miniapp.module.user.event;

import cn.jualn.miniapp.module.user.service.profile.ProfileUpdateCommand;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** Historical in-process event shape only. New writes do not publish an audit candidate. */
@Getter
@AllArgsConstructor
public class UserProfileUpdatedEvent {

    private final Long userId;

    private final ProfileUpdateCommand updateBO;
}
