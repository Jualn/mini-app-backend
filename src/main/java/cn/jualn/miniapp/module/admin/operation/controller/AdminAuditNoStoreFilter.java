package cn.jualn.miniapp.module.admin.operation.controller;
import cn.jualn.miniapp.common.web.NoStoreFilter;
import org.springframework.stereotype.Component;
@Component @org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE+20)
public class AdminAuditNoStoreFilter extends NoStoreFilter {
    public AdminAuditNoStoreFilter() {
        super(AdminAuditHttpAccess::resource, false);
    }
}
