package cn.jualn.miniapp.module.activity.web.registration;

import cn.jualn.miniapp.module.activity.model.registration.ActivityFormBO;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationBO;
import cn.jualn.miniapp.module.activity.web.management.AdminActivityFormVO;
import org.mapstruct.Mapper;
@Mapper(componentModel = "spring")
public interface ActivityRegistrationConverter {
    ActivityRegistrationVO toVO(ActivityRegistrationBO bo);
    AdminActivityRegistrationVO toAdminVO(ActivityRegistrationBO bo);
    ActivityFormVO toFormVO(ActivityFormBO bo);
    AdminActivityFormVO toAdminFormVO(ActivityFormBO bo);
}
