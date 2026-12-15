package cn.jualn.miniapp.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.util.ClassUtils;

import java.nio.file.Files;
import java.time.Clock;
import java.util.Set;
import java.util.TreeSet;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards temporal infrastructure invariants.
 * <p>
 * These checks scan source files and bean method metadata to verify that no code bypasses
 * the unified time infrastructure established by the Temporal Foundation.
 */
class TemporalArchitectureTest {

    private static final Path MAIN_SRC = Path.of("src/main/java/cn/jualn/miniapp");

    /**
     * Business zone must be defined only in TimeConfig. No class outside
     * TimeConfig may construct ZoneId.of("Asia/Shanghai") or ZoneId.of("+08:00").
     */
    @Test
    void businessZoneDefinedOnlyInTimeConfig() throws Exception {
        List<String> violations = new ArrayList<>();
        try (var files = Files.walk(MAIN_SRC)) {
            files.filter(f -> f.getFileName().toString().endsWith(".java"))
                    .filter(f -> !f.toString().replace('\\', '/').endsWith("config/TimeConfig.java"))
                    .forEach(f -> {
                        try {
                            String content = Files.readString(f);
                            if (content.contains("ZoneId.of(\"Asia/Shanghai\")")
                                    || content.contains("ZoneId.of(\"+08:00\")")) {
                                violations.add(f.toString());
                            }
                        } catch (Exception ignored) {}
                    });
        }
        assertTrue(violations.isEmpty(),
                () -> "ZoneId.of(\"Asia/Shanghai\") or ZoneId.of(\"+08:00\") found outside TimeConfig: " + violations);
    }

    /**
     * No code may call ZoneId.systemDefault(). The platform must never
     * rely on JVM default timezone.
     */
    @Test
    void noSystemDefaultZone() throws Exception {
        List<String> violations = new ArrayList<>();
        try (var files = Files.walk(MAIN_SRC)) {
            files.filter(f -> f.getFileName().toString().endsWith(".java"))
                    .filter(f -> !f.toString().replace('\\', '/').contains("/test/"))
                    .forEach(f -> {
                        try {
                            String content = Files.readString(f);
                            if (content.contains("ZoneId.systemDefault()")) {
                                violations.add(f.toString());
                            }
                        } catch (Exception ignored) {}
                    });
        }
        assertTrue(violations.isEmpty(),
                () -> "ZoneId.systemDefault() found in main sources: " + violations);
    }

    /**
     * No SimpleDateFormat or java.util.Date instantiation in business code.
     * All date handling must use java.time API.
     */
    @Test
    void noLegacyDateApi() throws Exception {
        List<String> violations = new ArrayList<>();
        try (var files = Files.walk(MAIN_SRC)) {
            files.filter(f -> f.getFileName().toString().endsWith(".java"))
                    .filter(f -> !f.toString().replace('\\', '/').contains("/third/"))
                    .forEach(f -> {
                        try {
                            String content = Files.readString(f);
                            if (content.contains("new SimpleDateFormat(")) {
                                violations.add(f + ": new SimpleDateFormat(");
                            }
                            if (content.contains("new java.util.Date(") && !content.contains("Date.from(")) {
                                violations.add(f + ": new java.util.Date(");
                            }
                        } catch (Exception ignored) {}
                    });
        }
        assertTrue(violations.isEmpty(),
                () -> "Legacy date API (SimpleDateFormat, java.util.Date) found: " + violations);
    }

    /**
     * Only TimeConfig defines a Clock bean. No other @Configuration class
     * may define a Clock bean.
     */
    @Test
    void singleClockBeanSource() throws Exception {
        Path productionClasses = Path.of(TimeConfig.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI());
        var reader = new SimpleMetadataReaderFactory();
        var producers = new TreeSet<String>();
        try (var files = Files.walk(productionClasses.resolve("cn/jualn/miniapp"))) {
            for (Path type : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                var metadata = reader.getMetadataReader(
                        new org.springframework.core.io.FileSystemResource(type)).getAnnotationMetadata();
                collectClockProducers(metadata, producers);
            }
        }
        assertEquals(Set.of(TimeConfig.class.getName() + "#applicationClock"), producers);
        try (var context = new AnnotationConfigApplicationContext(TimeConfig.class, MybatisPlusConfig.class)) {
            assertEquals(Set.of("applicationClock"), context.getBeansOfType(Clock.class).keySet());
            assertTrue(context.containsBean("metaObjectHandler"));
        }
    }

    @Test
    void guardDetectsClockProducersButDoesNotTreatInjectedClockAsASecondBean() {
        var actual = new TreeSet<String>();
        collectClockProducers(AnnotationMetadata.introspect(ClockMethodExamples.class), actual);
        assertEquals(Set.of(ClockMethodExamples.class.getName() + "#otherClock"), actual);
        assertFalse(actual.contains(ClockMethodExamples.class.getName() + "#clockConsumer"));
    }

    private static void collectClockProducers(AnnotationMetadata metadata, Set<String> producers) {
        for (var method : metadata.getAnnotatedMethods(Bean.class.getName())) {
            var type = ClassUtils.resolveClassName(method.getReturnTypeName(),
                    TemporalArchitectureTest.class.getClassLoader());
            if (Clock.class.isAssignableFrom(type)) {
                producers.add(metadata.getClassName() + "#" + method.getMethodName());
            }
        }
    }

    static class ClockMethodExamples {
        @Bean Clock otherClock() {
            return Clock.systemUTC();
        }

        @Bean String clockConsumer(Clock clock) {
            return clock.getZone().getId();
        }
    }

    /**
     * MyBatis metaObjectHandler must inject Clock (not call LocalDateTime.now() directly).
     * This prevents untestable auto-fill timestamps.
     */
    @Test
    void metaObjectHandlerInjectsClock() throws Exception {
        List<String> violations = new ArrayList<>();
        try (var files = Files.walk(MAIN_SRC)) {
            files.filter(f -> f.getFileName().toString().endsWith(".java"))
                    .forEach(f -> {
                        try {
                            String content = Files.readString(f);
                            // If it's a MetaObjectHandler but doesn't reference Clock, flag it
                            if (content.contains("MetaObjectHandler")
                                    && !content.contains("Clock ")
                                    && !content.contains("Clock;")
                                    && !content.contains("(Clock")) {
                                violations.add(f.toString());
                            }
                        } catch (Exception ignored) {}
                    });
        }
        assertTrue(violations.isEmpty(),
                () -> "MetaObjectHandler must inject Clock: " + violations);
    }

    /**
     * All local date-time formatters must derive from the shared pattern constants,
     * not redefine "yyyy-MM-dd HH:mm:ss" independently.
     */
    @Test
    void noDuplicateDateTimePatterns() throws Exception {
        List<String> violations = new ArrayList<>();
        // Files allowed to define the pattern (JacksonConfig is the authority)
        var allowed = java.util.Set.of(
                "config/JacksonConfig.java",
                "common/time/PlatformTime.java");
        try (var files = Files.walk(MAIN_SRC)) {
            files.filter(f -> f.getFileName().toString().endsWith(".java"))
                    .filter(f -> {
                        String path = f.toString().replace('\\', '/');
                        return allowed.stream().noneMatch(path::endsWith);
                    })
                    .forEach(f -> {
                        try {
                            String content = Files.readString(f);
                            // Check for inline pattern definition (not referencing a constant)
                            if (content.contains("ofPattern(\"yyyy-MM-dd HH:mm:ss\")")
                                    && !content.contains("FORMAT_LEGACY")
                                    && !content.contains("DATE_TIME_FORMAT")) {
                                violations.add(f.toString());
                            }
                        } catch (Exception ignored) {}
                    });
        }
        assertTrue(violations.isEmpty(),
                () -> "Duplicate yyyy-MM-dd HH:mm:ss pattern outside JacksonConfig/PlatformTime: " + violations);
    }
}