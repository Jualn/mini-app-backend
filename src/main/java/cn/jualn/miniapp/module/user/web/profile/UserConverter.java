package cn.jualn.miniapp.module.user.web.profile;

import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.service.profile.CurrentProfile;
import cn.jualn.miniapp.module.user.service.profile.ProfileUpdateCommand;
import cn.jualn.miniapp.module.user.bo.UserPublicProfileBO;
import cn.jualn.miniapp.module.user.bo.UserAgreementBO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserConverter {

    ProfileUpdateCommand toCommand(UserProfileUpdateRequest updateRequest);

    @Mapping(target = "statusDesc", expression = "java(resolveStatusDesc(userProfile.getStatus()))")
    @Mapping(target = "banned", expression = "java(isBanned(userProfile.getStatus()))")
    @Mapping(target = "muted", expression = "java(isMuted(userProfile.getStatus()))")
    @Mapping(target = "capabilities", expression = "java(userProfile.capabilities())")
    UserProfileResponse toResponse(CurrentProfile userProfile);

    UserPublicProfileResponse toPublicResponse(UserPublicProfileBO profileBO);

    @Mapping(target = "agreed", expression = "java(true)")
    UserAgreementStatusResponse toAgreementStatus(UserAgreementBO userAgreement);

    default String resolveStatusDesc(UserStatus statusCode) {
        return statusCode.getDesc();
    }

    default boolean isBanned(UserStatus status) {
        return UserStatus.BANNED == status;
    }

    default boolean isMuted(UserStatus status) {
        return UserStatus.MUTED == status;
    }

    default Integer resolveStatusCode(UserStatus status) {
        return status.getCode();
    }
}
