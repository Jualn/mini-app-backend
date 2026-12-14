package cn.jualn.miniapp.web;

import cn.jualn.miniapp.common.web.NoStoreFilter;
import cn.jualn.miniapp.module.admin.auth.support.AdminBrowserSession;

import java.util.Set;

import org.springframework.stereotype.Component;

@Component
public class SessionNoStoreFilter extends NoStoreFilter {
    private static final Set<String> PATHS = Set.of(
            "/v1/auth", "/v1/auth/login", "/v1/auth/logout", "/v1/admin/auth/logout", AdminBrowserSession.PATH);

    public SessionNoStoreFilter() {
        super(PATHS::contains, false);
    }
}
