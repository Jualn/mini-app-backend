package cn.jualn.miniapp.module.authorization.service.catalog;

import cn.jualn.miniapp.module.authorization.model.RbacModels.*;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** The frozen formal release is the only executable capability definition. */
@Component
public class RbacCatalog {
    public record Entry(String code, Set<String> namespaces, Set<String> permissions,
                        String description, String name, String assignmentPolicy) {
        public Entry { namespaces = Set.copyOf(namespaces); permissions = Set.copyOf(permissions); }
    }
    private final Map<String, Entry> permissions;
    private final Map<String, Entry> roles;
    private final Set<String> namespaces;
    private final String digest;
    private final ObjectMapper json = new ObjectMapper();

    public RbacCatalog() {
        try (var stream = new ClassPathResource("rbac/rbac-v1.json").getInputStream()) {
            byte[] bytes = stream.readAllBytes(); digest = hash(bytes);
            JsonNode root = json.readTree(bytes);
            namespaces = strings(root.required("namespaces"));
            permissions = load(root.required("permissions"), false);
            roles = load(root.required("roles"), true);
            for (var r : roles.values()) {
                if (!permissions.keySet().containsAll(r.permissions()) || !namespaces.containsAll(r.namespaces()))
                    throw new IllegalStateException("Undefined role member or namespace");
                for (String n : r.namespaces())
                    if (r.permissions().stream().noneMatch(p -> permissions.get(p).namespaces().contains(n)))
                        throw new IllegalStateException("Empty role namespace");
            }
        } catch (IOException e) { throw new IllegalStateException("Cannot read formal catalog", e); }
    }
    private Map<String, Entry> load(JsonNode nodes, boolean role) {
        Map<String, Entry> result = new TreeMap<>();
        for (var n : nodes) {
            String code = n.required("code").asText();
            String policy = n.required("assignmentPolicy").asText();
            if (code.contains("*") || !Set.of("ROOT_ONLY", "DUTY").contains(policy)
                    || result.put(code, new Entry(code, strings(n.required("namespaces")),
                    role ? strings(n.required("permissionCodes")) : Set.of(),
                    role ? null : n.required("description").asText(), role ? n.required("name").asText() : null, policy)) != null)
                throw new IllegalStateException("Invalid formal definition");
        }
        return Collections.unmodifiableMap(result);
    }
    private Set<String> strings(JsonNode array) {
        Set<String> result = new TreeSet<>();
        for (var n : array) if (!n.isTextual() || !result.add(n.asText()))
            throw new IllegalStateException("Invalid definition members");
        return Set.copyOf(result);
    }
    public String digest() { return digest; }
    public Collection<Entry> permissions() { return permissions.values(); }
    public Collection<Entry> roles() { return roles.values(); }
    public Entry role(String code) { return roles.get(code); }
    public Entry permission(String code) { return permissions.get(code); }
    public boolean namespaceKnown(String namespace) { return namespaces.contains(namespace); }
    public boolean supports(String namespace, Set<String> codes) {
        return !codes.isEmpty() && codes.stream().allMatch(p -> permissions.containsKey(p)
                && permissions.get(p).namespaces().contains(namespace));
    }
    public List<String> rolePermissions(String code, String namespace) {
        var role = roles.get(code);
        if (role == null || !role.namespaces().contains(namespace)) return List.of();
        return role.permissions().stream().filter(p -> permissions.get(p).namespaces().contains(namespace)).sorted().toList();
    }
    public List<OwnerCapability> ownerCapabilities(List<Grant> grants, Map<String, Definition> definitions) {
        var root = grants.stream().filter(g -> "ROOT".equals(g.roleCode()) && g.expiresAt() == null
                && g.allows("authorization:root-manage", "AUTHORIZATION")).findFirst();
        if (root.isEmpty()) return List.of();
        Map<String, List<String>> byNamespace = new TreeMap<>();
        permissions.values().forEach(p -> p.namespaces().stream().filter(n -> !"AUTHORIZATION".equals(n))
                .forEach(n -> byNamespace.computeIfAbsent(n, ignored -> new ArrayList<>()).add(p.code())));
        return byNamespace.entrySet().stream().map(e -> new OwnerCapability(root.get().assignmentId(), e.getKey(),
                "GLOBAL", e.getValue().stream().sorted().toList())).toList();
    }
    public String runtimeVersion(List<Definition> permissionRows, List<Definition> roleRows) { return digest; }
    public boolean permissionDefined(String code, Map<String, Definition> rows) {
        return permissions.containsKey(code) && rows.containsKey(code);
    }
    public boolean roleDefined(String code, Map<String, Definition> rows, Map<String, Definition> permissionRows) {
        var r = roles.get(code);
        return r != null && rows.containsKey(code) && r.permissions().stream().allMatch(p -> permissionDefined(p, permissionRows));
    }
    public void verify(List<Definition> permissionRows, List<Definition> roleRows, List<Member> memberRows) {
        verifyRows(permissionRows, permissions); verifyRows(roleRows, roles);
        Set<Member> expected = new HashSet<>();
        roles.values().forEach(r -> r.permissions().forEach(p -> expected.add(new Member(r.code(), p))));
        var current = memberRows.stream().filter(m -> roles.containsKey(m.roleCode())).toList();
        if (current.size() != expected.size() || !expected.equals(new HashSet<>(current))) throw RbacProblems.unavailable();
    }
    private void verifyRows(List<Definition> rows, Map<String, Entry> entries) {
        Map<String, Definition> indexed = new HashMap<>();
        for (var row : rows) if (indexed.put(row.getCode(), row) != null) throw RbacProblems.unavailable();
        for (var entry : entries.values()) {
            var row = indexed.get(entry.code());
            try {
                if (row == null || !digest.equals(row.getCatalogDigest())
                        || !entry.namespaces().equals(strings(json.readTree(row.getNamespaces())))) throw RbacProblems.unavailable();
            } catch (IOException | IllegalArgumentException e) { throw RbacProblems.unavailable(); }
        }
    }
    public static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
