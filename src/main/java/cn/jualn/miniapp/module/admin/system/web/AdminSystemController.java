package cn.jualn.miniapp.module.admin.system.web;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.admin.system.service.AdminSystemQueries;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/system")
public class AdminSystemController {

    private final AdminSystemQueries queries;
    private final AdminSystemConverter adminSystemConverter;

    @GetMapping("/overview")
    public ResponseEntity<AdminSystemOverviewResponse> getOverview() {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.SYSTEM_READ);
        return HttpResponses.noStore(adminSystemConverter.toResponse(queries.getOverview()));
    }
}
