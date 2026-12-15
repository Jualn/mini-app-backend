package cn.jualn.miniapp.module.authorization.service.catalog;

import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.TreeSet;
import java.util.Comparator;

@Component
public class UnifiedDutyCatalog {
    public record Template(String dutyCode, String roleCode, String namespace, List<String> permissions,
                           Set<String> targetTypes) {
    }

    private final Map<String, Template> templates;
    private final RbacCatalog rbac;
    private final String digest;

    public boolean supported(String code) {
        return templates.containsKey(code);
    }

    public String runtimeVersion(String rbacVersion) {
        return RbacCatalog.hash((rbacVersion + "|" + digest).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public UnifiedDutyCatalog(RbacCatalog rbac) {
        this.rbac = rbac;
        var loaded = new LinkedHashMap<String, Template>();
        try (var in = new ClassPathResource("rbac/duty-templates-v1.json").getInputStream()) {
            var json = new ObjectMapper();
            byte[] bytes = in.readAllBytes();
            digest = RbacCatalog.hash(bytes);
            var root = json.readTree(bytes);
            for (var n : root.required("templates")) {
                List<String> permissions = json.readerForListOf(String.class).readValue(n.required("permissionCodes"));
                List<String> targets = json.readerForListOf(String.class).readValue(n.required("targetTypes"));
                var t = new Template(n.required("dutyCode").asText(), n.required("roleCode").asText(), n.required("namespace").asText(), permissions, Set.copyOf(targets));
                if ("ROOT".equals(t.roleCode()) || "AUTHORIZATION".equals(t.namespace())
                        || !new TreeSet<>(permissions).equals(new TreeSet<>(rbac.rolePermissions(t.roleCode(), t.namespace())))
                        || loaded.put(t.dutyCode(), t) != null)
                    throw new IllegalStateException("Invalid controlled duty mapping");
            }
            templates = Map.copyOf(loaded);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load controlled duty mappings", e);
        }
    }

    public List<Template> templates() {
        return templates.values().stream().sorted(Comparator.comparing(Template::dutyCode)).toList();
    }

    public Template template(String code) {
        var t = templates.get(code);
        if (t == null) throw RbacProblems.invalid("dutyCode");
        return t;
    }

    public boolean retiredPointsDuty(String code) {
        return code != null && Set.of("POINTS_APPLICATION_READ", "POINTS_CORRECTION", "POINTS_GRANT_CORRECT",
                "POINTS_GRANT_REVOKE", "POINTS_LEDGER_READ", "POINTS_PERSON_LEDGER", "POINTS_REVIEW",
                "POINTS_STATS_ACCEPTING", "POINTS_STATS_CURRENT", "SERVICE_HOURS_REPORT",
                "SERVICE_PERSON_HISTORY_REPORT").contains(code) && !supported(code);
    }

    public boolean ready(String code, List<RbacModels.Definition> ps, List<RbacModels.Definition> rs) {
        if (!supported(code)) return false;
        var t = template(code);
        var pi = ps.stream().collect(java.util.stream.Collectors.toMap(RbacModels.Definition::getCode,java.util.function.Function.identity()));
        var ri = rs.stream().collect(java.util.stream.Collectors.toMap(RbacModels.Definition::getCode,java.util.function.Function.identity()));
        // A formal Duty must resolve all dependencies in the same release.
        return rbac.roleDefined(t.roleCode(), ri, pi);
    }
}
