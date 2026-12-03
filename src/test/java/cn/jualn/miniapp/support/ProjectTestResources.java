package cn.jualn.miniapp.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Managed fixtures only. Credentials stay in the child environment, outside argv and reports. */
public final class ProjectTestResources {
    private ProjectTestResources() {}
    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing managed test input: " + name);
        return value;
    }
    private static com.fasterxml.jackson.databind.JsonNode resource() {
        try {
            var value = new ObjectMapper().readTree(Files.readString(Path.of(required("JUALN_TEST_RESOURCE_FILE"))));
            String project = value.path("Project").asText();
            if (!project.equals("jualn-campus-test") && !project.matches("jualn-campus-special-test-[a-f0-9]{16}"))
                throw new IllegalStateException("Only managed TEST or exclusive test resources are accepted");
            String environment = project.substring("jualn-campus-".length());
            if (!environment.equals(value.path("Environment").asText())) throw new IllegalStateException("Test environment mismatch");
            var lockFile = Path.of(required("LOCALAPPDATA"), "JualnCampus", "environments", environment + ".lock");
            var lease = new ObjectMapper().readTree(Files.readString(lockFile));
            long owner = value.path("ProcessId").asLong();
            if (!value.path("RunId").asText().equals(lease.path("RunId").asText())
                    || owner != lease.path("ProcessId").asLong() || !project.equals(lease.path("Project").asText())
                    || ProcessHandle.of(owner).filter(ProcessHandle::isAlive).isEmpty())
                throw new IllegalStateException("The test resource has no matching live lease");
            // Windows FileShare.Read permits identity reads but denies a second writer while the runner holds the lease.
            try (var ignored = java.nio.channels.FileChannel.open(lockFile, java.nio.file.StandardOpenOption.WRITE)) {
                throw new IllegalStateException("The test environment lease has already ended");
            } catch (java.io.IOException expectedWhileLeased) { /* Sharing violation proves the runner still owns the file. */ }
            return value;
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Cannot read managed test identity", error);
        }
    }
    public static DataSource database() {
        var value = resource();
        String schema = value.path("Schema").asText();
        String user = required("JUALN_TEST_DB_USER");
        int port = value.path("MySqlPort").asInt();
        if (!schema.matches("campus_(audit_test_auth1|async_[a-f0-9]{16})") || port < 1024 || port > 65535
                || !user.equals(value.path("DbUser").asText()) || user.equalsIgnoreCase("root"))
            throw new IllegalStateException("Unowned test database or account");
        var source = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:" + port + "/" + schema
                + "?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true",
                user, required("JUALN_TEST_DB_PASSWORD"));
        var db = new JdbcTemplate(source);
        String expected = value.path("ServerUuid").asText();
        if (expected.isBlank() || !expected.equals(db.queryForObject("SELECT @@server_uuid", String.class))
                || !schema.equals(db.queryForObject("SELECT DATABASE()", String.class))
                || !user.equals(db.queryForObject("SELECT SUBSTRING_INDEX(CURRENT_USER(),'@',1)", String.class)))
            throw new IllegalStateException("Actual MySQL identity differs from the leased resource");
        return source;
    }
    public static String redisKeyPrefix() {
        String runId = resource().path("RunId").asText();
        if (!runId.matches("[a-f0-9]{32}")) throw new IllegalStateException("Invalid test run identity");
        return "jualn:async:it:" + runId + ":";
    }
    public static LettuceConnectionFactory redis() {
        var value = resource();
        int port = value.path("RedisPort").asInt();
        String marker = value.path("RedisMarker").asText();
        if (port < 1024 || port > 65535 || !marker.equals(value.path("Project").asText()))
            throw new IllegalStateException("Unowned test Redis");
        var server = new RedisStandaloneConfiguration("127.0.0.1", port);
        String user = required("JUALN_TEST_REDIS_USER");
        if (!user.equals(value.path("RedisUser").asText())) throw new IllegalStateException("Unexpected Redis account");
        server.setUsername(user);
        server.setPassword(RedisPassword.of(required("JUALN_TEST_REDIS_PASSWORD")));
        var client = LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(5)).build();
        var factory = new LettuceConnectionFactory(server, client);
        try {
            factory.afterPropertiesSet(); factory.start();
            if (!marker.equals(new StringRedisTemplate(factory).opsForValue().get("__jualn_test_instance")))
                throw new IllegalStateException("Actual Redis identity differs from the leased resource");
            return factory;
        } catch (RuntimeException error) { factory.destroy(); throw error; }
    }
    public static String exclusiveRedisContainer() throws Exception {
        var value = resource();
        String project = value.path("Project").asText(), container = value.path("RedisContainer").asText();
        if (!project.startsWith("jualn-campus-special-test-") || !container.matches("[a-f0-9]{64}"))
            throw new IllegalStateException("Instance failure injection requires an exclusive test container");
        Process probe = new ProcessBuilder("docker", "container", "ls", "-a", "--no-trunc",
                "--filter", "id=" + container, "--filter", "label=com.docker.compose.project=" + project,
                "--format", "{{.ID}}")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (!probe.waitFor(10, TimeUnit.SECONDS) || probe.exitValue() != 0
                    || !container.equals(new String(probe.getInputStream().readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8).trim()))
                throw new IllegalStateException("Exclusive Redis container ownership changed");
        } finally { if (probe.isAlive()) probe.destroyForcibly(); }
        return container;
    }
}
