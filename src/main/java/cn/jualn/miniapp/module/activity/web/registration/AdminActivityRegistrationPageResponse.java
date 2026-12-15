package cn.jualn.miniapp.module.activity.web.registration;

import java.util.List;

public record AdminActivityRegistrationPageResponse(
        List<AdminActivityRegistrationResponse> items,
        int page,
        int pageSize,
        long totalItems) {
}
