package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UnifiedR3PolicyTest {
    @Test
    void allFormalDutiesHaveExactDefinitionsAndRealTargetRestrictions() throws Exception {
        var json = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        String resource;
        try (var in = getClass().getResourceAsStream("/rbac/duty-templates-v1.json")) {
            assertNotNull(in, "Backend duty catalog");
            resource = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
        var lock = json.readTree(Files.readString(Path.of("tools", "contracts.lock.json")));
        var expectedHash = lock.required("files").required("api/catalogs/duty-templates-v1.json").textValue();
        var actualHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(resource.getBytes(StandardCharsets.UTF_8)));
        assertEquals(expectedHash, actualHash, "Backend catalog must match the pinned Contracts input");

        var rows = json.readTree(resource).required("templates");
        assertTrue(rows.isArray() && !rows.isEmpty(), "Expected formal duty definitions");
        var expected = new LinkedHashMap<String, UnifiedDutyCatalog.Template>();
        for (var row : rows) {
            String id = identifier(row, "dutyCode");
            var template = new UnifiedDutyCatalog.Template(id, identifier(row, "roleCode"),
                    identifier(row, "namespace"), values(row, "permissionCodes", id),
                    Set.copyOf(values(row, "targetTypes", id)));
            assertNull(expected.putIfAbsent(id, template), "Duplicate pinned duty: " + id);
        }

        var catalog = new RbacCatalog();
        var duties = new UnifiedDutyCatalog(catalog);
        var actual = new LinkedHashMap<String, UnifiedDutyCatalog.Template>();
        for (var duty : duties.templates()) {
            assertNull(actual.putIfAbsent(duty.dutyCode(), duty), "Duplicate loaded duty: " + duty.dutyCode());
            assertEquals(catalog.rolePermissions(duty.roleCode(), duty.namespace()).stream().sorted().toList(),
                    duty.permissions(), duty.dutyCode());
        }
        assertEquals(expected.keySet(), actual.keySet(), "Formal duty identifiers");
        assertEquals(expected, actual, "Formal duty definitions");
        expected.forEach((id, template) -> assertEquals(template, duties.template(id), id));

        assertEquals(Set.of("ORGANIZATION"), duties.template("ARTICLE_EDIT").targetTypes());
        assertEquals(Set.of("ORGANIZATION", "PLATFORM"), duties.template("SERVICE_HOURS_RECOGNIZE").targetTypes());
        assertEquals(Set.of("PLATFORM"), duties.template("POINTS_PERSON_HISTORY_REPORT").targetTypes());
        assertNull(catalog.role("POINTS_REVIEWER"));
    }

    private static String identifier(JsonNode row, String field) {
        String id = row.required(field).textValue();
        assertTrue(id != null && id.matches("[A-Z][A-Z0-9_]*"), "Invalid " + field + ": " + id);
        return id;
    }

    private static List<String> values(JsonNode row, String field, String id) {
        var values = row.required(field);
        assertTrue(values.isArray() && !values.isEmpty(), id + " " + field);
        var seen = new HashSet<String>();
        var entries = new ArrayList<String>();
        for (var value : values) {
            String entry = value.textValue();
            assertTrue(entry != null && !entry.isBlank() && entry.equals(entry.trim()), id + " " + field);
            assertTrue(seen.add(entry), id + " duplicate " + field + ": " + entry);
            entries.add(entry);
        }
        return List.copyOf(entries);
    }
}
