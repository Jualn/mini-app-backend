package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;

import cn.jualn.miniapp.module.authorization.model.RbacModels;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class RbacLocalManagementSupportTest {
    @Test void rootProjectionComesFromTheSameFormalReleaseInEveryEnvironment() {
        var catalog=new RbacCatalog();
        var root=new RbacModels.Grant("root-id","ROOT","AUTHORIZATION","GLOBAL",java.util.List.of("authorization:root-manage"),null);
        var caps=catalog.ownerCapabilities(java.util.List.of(root),java.util.Map.of());
        assertTrue(caps.stream().anyMatch(c->c.namespace().equals("POINTS")&&c.permissionCodes().contains("points:service-proposal-review")));
        assertFalse(caps.stream().anyMatch(c->c.permissionCodes().contains("points:review")));
        assertFalse(caps.stream().anyMatch(c->c.namespace().equals("ARTICLE")&&c.permissionCodes().contains("review:decide")));
        assertTrue(caps.stream().allMatch(c->c.rootAssignmentId().equals("root-id")));
        assertTrue(catalog.ownerCapabilities(java.util.List.of(),java.util.Map.of()).isEmpty());
    }


    @Test void implementedModulesAreSupportedWithoutPublishingDefinitions() {
        var catalog=new RbacCatalog();
        assertTrue(catalog.supports("USER",Set.of("user:read","user:manage")));
        assertTrue(catalog.supports("IDENTITY",Set.of("identity:read","identity:map-manage")));
        assertTrue(catalog.supports("ORGANIZATION",Set.of("organization:read","organization:map-manage")));
        assertTrue(catalog.supports("ORGANIZATION",Set.of("person-scope:manage")));
        assertTrue(catalog.supports("ARTICLE",Set.of("article:read","article:edit","article-category:manage")));
        assertTrue(catalog.supports("ACTIVITY",Set.of("activity:read","activity:publish")));
        assertTrue(catalog.supports("LEARNING_TASK",Set.of("learning-task:read","learning-submission:review")));
        assertTrue(catalog.supports("POINTS",Set.of("points:service-proposal-review")));
        assertFalse(catalog.supports("POINTS",Set.of("points:review")));
        assertFalse(catalog.supports("POST",Set.of("post:restore")));
        assertFalse(catalog.supports("USER",Set.of("user:role")));
        assertFalse(catalog.supports("SYSTEM",Set.of("system:configure")));
        assertFalse(catalog.supports("USER",Set.of("article:read")));
    }
    @Test void implementedSupportDoesNotDependOnProfileDatabaseOrRetiredSwitch() {
        for (String profile : java.util.List.of("dev", "prod", "test")) {
            var environment = new MockEnvironment()
                    .withProperty("admin-auth.local-management.enabled", "false")
                    .withProperty("spring.datasource.url", "jdbc:mysql://remote.internal:3306/campus");
            environment.setActiveProfiles(profile);
            new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                    .withInitializer(context -> context.setEnvironment(environment))
                    .withBean(RbacCatalog.class).run(context -> {
            assertNull(context.getStartupFailure());
            var catalog = context.getBean(RbacCatalog.class);
            assertTrue(catalog.supports("USER", Set.of("user:read")));
            assertTrue(catalog.supports("POINTS", Set.of("points:service-proposal-review")));
            assertFalse(catalog.supports("POINTS", Set.of("points:review")));
            assertFalse(catalog.supports("POINTS", Set.of("points:rule-manage")));
            assertFalse(catalog.supports("SYSTEM", Set.of("system:configure")));
                    });
        }
    }
}
