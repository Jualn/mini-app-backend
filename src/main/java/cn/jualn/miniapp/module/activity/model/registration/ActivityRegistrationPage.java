package cn.jualn.miniapp.module.activity.model.registration;

import java.util.List;

public record ActivityRegistrationPage(
        List<ActivityRegistrationDetails> items, int page, int pageSize, long totalItems) {
}
