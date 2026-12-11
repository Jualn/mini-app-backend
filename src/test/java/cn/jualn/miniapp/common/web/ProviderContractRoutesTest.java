package cn.jualn.miniapp.common.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "provider.contract.bundle", matches = ".+")
class ProviderContractRoutesTest {
    private static final Set<String> METHODS = Set.of("get", "post", "put", "patch", "delete", "options", "head", "trace");

    @Test
    void springControllerRoutesMatchFrozenHttpContract() throws Exception {
        var json = new ObjectMapper();
        JsonNode lock = json.readTree(Path.of("tools/http-foundation-contract.lock.json").toFile());
        byte[] bundle = Files.readAllBytes(Path.of(System.getProperty("provider.contract.bundle")));
        assertEquals(lock.path("bundleSha256").asText(),
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bundle)));

        var declared = new TreeMap<String, String>();
        json.readTree(bundle).path("paths").fields().forEachRemaining(path ->
                path.getValue().fields().forEachRemaining(operation -> {
                    if (METHODS.contains(operation.getKey()) && inScope(path.getKey())) {
                        declared.put(route(operation.getKey(), path.getKey()),
                                operation.getValue().path("operationId").asText());
                    }
                }));
        Map<String, String> mapped = controllerRoutes();
        var missing = new TreeSet<String>();
        declared.forEach((route, operation) -> {
            if (!mapped.containsKey(route) && !mapped.containsKey("ANY " + route.substring(route.indexOf(' ') + 1))
                    && !(route.startsWith("HEAD ") && mapped.containsKey("GET " + route.substring(5)))) {
                missing.add(route + " (" + operation + ")");
            }
        });
        var undeclared = new TreeSet<String>();
        mapped.forEach((route, handler) -> {
            if (!declared.containsKey(route)) undeclared.add(route + " (" + handler + ")");
        });

        assertTrue(missing.isEmpty() && undeclared.isEmpty(),
                () -> "HTTP contract " + lock.path("sourceRevision").asText()
                + " has " + missing.size() + " missing operations and "
                + undeclared.size() + " undeclared mappings:\n"
                + String.join("\n", missing) + "\nUndeclared:\n" + String.join("\n", undeclared));
        System.out.printf("Provider route parity for %s: %d declared operations, %d explicit mappings%n",
                lock.path("sourceRevision").asText(), declared.size(), mapped.size());
    }

    private Map<String, String> controllerRoutes() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        var mapping = new ControllerMappings();
        var routes = new TreeMap<String, String>();
        for (var bean : scanner.findCandidateComponents("cn.jualn.miniapp")) {
            Class<?> type = Class.forName(bean.getBeanClassName(), false, getClass().getClassLoader());
            if (!type.getProtectionDomain().getCodeSource().getLocation()
                    .equals(HttpResponses.class.getProtectionDomain().getCodeSource().getLocation())) continue;
            for (Method method : type.getDeclaredMethods()) {
                var info = mapping.mapping(method, type);
                if (info == null) continue;
                var verbs = info.getMethodsCondition().getMethods().stream().map(RequestMethod::name).toList();
                for (String path : info.getPatternValues()) {
                    if (!inScope(path)) continue;
                    for (String verb : verbs.isEmpty() ? Set.of("ANY") : verbs) {
                        routes.put(route(verb, path), type.getSimpleName() + "." + method.getName());
                    }
                }
            }
        }
        return routes;
    }

    private static boolean inScope(String path) {
        return path.startsWith("/v1/")
                && !path.startsWith("/v1/auth/mobile-web/")
                && !path.startsWith("/v1/admin/mobile-web/")
                && !path.matches("/v1/articles/\\{[^/]+}/mobile-presentation")
                && !path.matches("/v1/growth-records/\\{[^/]+}/mobile-pdfs(?:/.*)?");
    }

    private static String route(String verb, String path) {
        return verb.toUpperCase(java.util.Locale.ROOT) + " " + path.replaceAll("\\{[^}]+}", "{}");
    }

    private static class ControllerMappings extends RequestMappingHandlerMapping {
        org.springframework.web.servlet.mvc.method.RequestMappingInfo mapping(Method method, Class<?> type) {
            return getMappingForMethod(method, type);
        }
    }
}
