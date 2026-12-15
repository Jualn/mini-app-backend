package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

public class FormalAuthorizationCatalogTest {
    @Test void allRuntimeDefinitionsComeFromThePinnedRelease() throws Exception {
        assertPinned(new RbacCatalog());
    }

    public static void assertPinned(RbacCatalog catalog) throws Exception {
        var json = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        var lock = json.readTree(Files.readString(Path.of("tools", "contracts.lock.json")));
        var digest = lock.required("files").required("api/catalogs/rbac-v1.json").textValue();
        assertEquals(digest, catalog.digest(), "Runtime RBAC digest must match frozen Contracts");
        try (var in = FormalAuthorizationCatalogTest.class.getResourceAsStream("/rbac/rbac-v1.json")) {
            assertNotNull(in);
            var source = json.readTree(in);
            assertCodes(source.required("permissions"), catalog.permissions());
            assertCodes(source.required("roles"), catalog.roles());
        }
    }

    private static void assertCodes(JsonNode rows, Collection<RbacCatalog.Entry> loaded) {
        assertTrue(rows.isArray() && !rows.isEmpty());
        var codes = new HashSet<String>();
        for (var row : rows) {
            String code = row.required("code").textValue();
            assertTrue(code != null && !code.isBlank() && codes.add(code), "Invalid or duplicate code " + code);
        }
        assertEquals(codes.size(), loaded.size());
        assertEquals(codes, loaded.stream().map(RbacCatalog.Entry::code).collect(Collectors.toSet()));
    }
}
