package cn.jualn.miniapp.module.setting.service;

import cn.jualn.miniapp.module.setting.model.UserSettings;
import cn.jualn.miniapp.module.setting.entity.UserSetting;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** 旧设置行与缓存值之间的映射，不覆盖账号、隐私预留列或更新时间。 */
@Mapper(componentModel = "spring")
interface UserSettingMapping {

    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "privacyShowLikes", ignore = true)
    @Mapping(target = "privacyAllowFollow", ignore = true)
    @Mapping(target = "privacyAllowMessage", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    UserSetting toEntity(UserSettings settings);

    UserSettings toSettings(UserSetting userSetting);
}
