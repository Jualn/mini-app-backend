package cn.jualn.miniapp.module.content.service.impl;

import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.content.bo.AdminContentListBO;
import cn.jualn.miniapp.module.content.bo.ManagementTarget;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AdminContentActionsTest {
    @Test void candidatesNeverGrantAnActionOrExpandTheTarget() {
        var grant = new RbacModels.Grant("a", "curator", "POST", "GLOBAL",
                List.of("content:read", "post:curate", "comment:dispose"), null);
        var decision = new RbacModels.Decision(1, RbacModels.Source.ASSIGNMENT, "v", "c",
                LocalDateTime.of(2026, 1, 1, 0, 0), true, List.of(grant));
        var item = new AdminContentListBO();
        item.setType("post");
        item.setManagementTarget(new ManagementTarget("POST", new ManagementTarget.BusinessTarget("PLATFORM", null)));
        item.setAvailableActions(List.of("pin", "take-down", "future"));
        AdminContentServiceImpl.restrictPlatformActions(item, decision);
        assertEquals(List.of("pin"), item.getAvailableActions());
        item.setType("comment");
        item.setAvailableActions(List.of("pin", "restore"));
        AdminContentServiceImpl.restrictPlatformActions(item, decision);
        assertEquals(List.of("restore"), item.getAvailableActions());
        item.setManagementTarget(new ManagementTarget("POST", new ManagementTarget.BusinessTarget("ORGANIZATION", "o")));
        AdminContentServiceImpl.restrictPlatformActions(item, decision);
        assertEquals(List.of(), item.getAvailableActions());
    }
}
