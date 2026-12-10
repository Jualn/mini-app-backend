package cn.jualn.miniapp.module.audit.controller.admin;

import cn.jualn.miniapp.common.web.NoStoreFilter;
import org.springframework.stereotype.Component;

@Component
public class ContentSafetyNoStoreFilter extends NoStoreFilter {
    public ContentSafetyNoStoreFilter() {
        super(path -> path.equals("/v1/admin/reviews") || path.startsWith("/v1/admin/reviews/"), true);
    }
}
