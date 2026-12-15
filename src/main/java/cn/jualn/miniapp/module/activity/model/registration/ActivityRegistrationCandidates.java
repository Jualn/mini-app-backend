package cn.jualn.miniapp.module.activity.model.registration;

import java.util.List;

public record ActivityRegistrationCandidates(List<Item> items, int page, int pageSize, long totalItems) {
    public record Item(long activityId, String title, int publishStatus, int lifecycleStatus) { }
}
