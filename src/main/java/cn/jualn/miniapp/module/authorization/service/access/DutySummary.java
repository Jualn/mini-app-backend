package cn.jualn.miniapp.module.authorization.service.access;

import java.util.List;

public record DutySummary(String userId, String authorizationVersion, String catalogVersion,
                          String evaluatedAt, String refreshAfter, List<DutySummaryItem> items) {

    public record DutySummaryItem(String dutyCode, boolean effective) {
    }
}
