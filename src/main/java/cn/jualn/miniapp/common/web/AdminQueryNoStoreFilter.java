package cn.jualn.miniapp.common.web;

import java.util.Set;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class AdminQueryNoStoreFilter extends NoStoreFilter {
    public AdminQueryNoStoreFilter() {
        super(path -> resource(path) || path.matches("/v1/admin/activities/[^/]+/registrations/[^/]+:invalidate")
                || path.matches("/v1/admin/activities/[^/]+/registrations/(?!export$)[^/]+"), false);
    }

    public static boolean resource(String path) {
        return Set.of("/v1/admin/attachments", "/v1/admin/attachments/batch", "/v1/admin/users/names", "/v1/admin/organizations/names",
                "/v1/admin/authorization/me/duty-summary").contains(path);
    }

}
