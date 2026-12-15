package cn.jualn.miniapp.module.user.service.profile;

import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Persistence mapping only; HTTP projection is handled separately. */
@Mapper(componentModel = "spring")
public interface ProfileMapping {
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "profileRevision", ignore = true)
    @Mapping(target = "avatarSnapshotKey", ignore = true)
    @Mapping(target = "backgroundSnapshotKey", ignore = true)
    @Mapping(target = "openid", ignore = true)
    @Mapping(target = "mpOpenid", ignore = true)
    @Mapping(target = "unionid", ignore = true)
    @Mapping(target = "phone", ignore = true)

    @Mapping(target = "status", ignore = true)
    @Mapping(target = "banReason", ignore = true)
    @Mapping(target = "banExpireAt", ignore = true)
    @Mapping(target = "lastLoginAt", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deletedAt", ignore = true)
    UserProfile toEntity(ProfileUpdateCommand updateBO);

    CurrentProfile toCurrentProfile(UserProfile userProfile);

    default UserStatus resolveStatus(Integer statusCode) {
        return UserStatus.fromCode(statusCode);
    }
}
