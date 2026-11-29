package dev.nexus;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FoundationIntegrationTest {
    private static final String IMAGE = "postgres@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73";
    private static final PostgreSQLContainer DATABASE = new PostgreSQLContainer(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("nexus_test").withUsername("nexus_test").withPassword("local-test-only");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private static ConfigurableApplicationContext context;
    private static String base;

    @BeforeAll static void start() {
        DATABASE.start();
        startApplication();
    }
    private static void startApplication() {
        context = new SpringApplicationBuilder(NexusApplication.class, TestRoutes.class).run(
                "--server.address=127.0.0.1", "--server.port=0",
                "--nexus.database.url=" + DATABASE.getJdbcUrl(),
                "--nexus.database.user=" + DATABASE.getUsername(),
                "--nexus.database.password=" + DATABASE.getPassword(),
                "--nexus.allowed-origins=http://localhost:9080,http://127.0.0.1:9080",
                "--nexus.database.max-pool-size=2", "--nexus.max-upload-bytes=1048576");
        base = "http://127.0.0.1:" + ((ServletWebServerApplicationContext)context).getWebServer().getPort();
    }
    @AfterAll static void stop() {
        if (context != null) context.close();
        DATABASE.stop();
    }
    private static HttpResponse<String> request(String method, String path, String body, String... headers) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(12));
        if (headers.length > 0) builder.headers(headers);
        return HTTP.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
    private static JsonNode json(HttpResponse<String> response) { return JSON.readTree(response.body()); }

    @Test @Order(1) void flywayCreatesDurableInstallationAndHealthIsTruthful() throws Exception {
        var system = request("GET", "/api/v1/system", null);
        assertEquals(200, system.statusCode(), system.body());
        var result = json(system);
        assertEquals("Nexus", result.path("name").asText());
        assertEquals("UP", result.path("database").path("status").asText());
        assertEquals("5", result.path("schemaVersion").asText());
        assertDoesNotThrow(() -> java.util.UUID.fromString(result.path("installationId").asText()));
        assertEquals(5, context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class));
        assertEquals(1, context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM platform_installation", Integer.class));
        assertEquals(200, request("GET", "/actuator/health/liveness", null).statusCode());
        var ready = request("GET", "/actuator/health/readiness", null);
        assertEquals(200, ready.statusCode());
        assertEquals("UP", json(ready).path("status").asText());
        assertFalse(ready.body().contains("jdbc"));
        assertEquals(404, request("GET", "/actuator/env", null).statusCode());
    }

    @Test @Order(2) void problemResponsesAreConsistentAndDoNotLeakInternalDetails() throws Exception {
        var notFound = request("GET", "/api/v1/not-real", null, "X-Request-Id", "request_test-12");
        assertProblem(notFound, 404, "NOT_FOUND");
        assertEquals("request_test-12", json(notFound).path("requestId").asText());
        assertEquals("request_test-12", notFound.headers().firstValue("X-Request-Id").orElseThrow());
        var bad = request("POST", "/test/mutation", "{broken", "X-Nexus-Request", "1", "Content-Type", "application/json");
        assertProblem(bad, 400, "INVALID_REQUEST");
        var invalid = request("POST", "/test/mutation", "{\"name\":\"\"}", "X-Nexus-Request", "1", "Content-Type", "application/json");
        assertProblem(invalid, 400, "INVALID_REQUEST");
        var method = request("POST", "/api/v1/system", "{}", "X-Nexus-Request", "1", "Content-Type", "application/json");
        assertProblem(method, 405, "METHOD_NOT_ALLOWED");
        var internal = request("GET", "/test/failure", null);
        assertProblem(internal, 500, "INTERNAL_ERROR");
        assertFalse(internal.body().contains("sensitive-database-detail"));
        assertFalse(internal.body().contains("IllegalStateException"));
    }

    @Test @Order(3) void mutationRequiresExplicitHeaderAndExactOriginWithoutPermissiveCors() throws Exception {
        String payload = "{\"name\":\"example\"}";
        assertProblem(request("POST", "/test/mutation", payload, "Content-Type", "application/json"), 403, "MUTATION_FORBIDDEN");
        assertProblem(request("POST", "/test/mutation", payload, "X-Nexus-Request", "1", "Origin", "https://untrusted.example", "Content-Type", "application/json"), 403, "MUTATION_FORBIDDEN");
        assertProblem(request("POST", "/test/mutation", payload, "X-Nexus-Request", "1", "Origin", "null", "Content-Type", "application/json"), 403, "MUTATION_FORBIDDEN");
        var allowed = request("POST", "/test/mutation", payload, "X-Nexus-Request", "1", "Origin", "http://localhost:9080", "Content-Type", "application/json");
        assertEquals(200, allowed.statusCode(), allowed.body());
        assertTrue(allowed.headers().firstValue("Access-Control-Allow-Origin").isEmpty());
        assertEquals(200, request("POST", "/test/mutation", payload, "X-Nexus-Request", "1", "Content-Type", "application/json").statusCode());
        assertProblem(request("POST", "/test/mutation", "example", "X-Nexus-Request", "1", "Content-Type", "text/plain"), 415, "UNSUPPORTED_MEDIA_TYPE");
        assertProblem(request("POST", "/test/mutation", payload, "X-Nexus-Request", "1", "Content-Type", "application/*"), 415, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test @Order(4) void rejectsOversizeRequestAndBoundsRequestIdentifiers() throws Exception {
        var large = request("POST", "/test/mutation", "x".repeat(1048577), "X-Nexus-Request", "1", "Content-Type", "application/json");
        assertProblem(large, 413, "PAYLOAD_TOO_LARGE");
        var response = request("GET", "/api/v1/system", null, "X-Request-Id", "x".repeat(80));
        String id = response.headers().firstValue("X-Request-Id").orElseThrow();
        assertNotEquals("x".repeat(80), id);
        assertDoesNotThrow(() -> java.util.UUID.fromString(id));
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElseThrow());
    }

    @Test @Order(4) void chunkedMutationCannotBypassTheDeclaredBodyLimit() throws Exception {
        byte[] oversized = "x".repeat(1048577).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var chunked = HttpRequest.newBuilder(URI.create(base + "/test/mutation"))
                .version(HttpClient.Version.HTTP_1_1).timeout(Duration.ofSeconds(12))
                .header("X-Nexus-Request", "1").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(oversized)))
                .build();
        assertEquals(-1, chunked.bodyPublisher().orElseThrow().contentLength());
        assertProblem(HTTP.send(chunked, HttpResponse.BodyHandlers.ofString()), 411, "LENGTH_REQUIRED");
    }

    @Test @Order(5) void restartingApplicationPreservesInstallationAndDoesNotReapplyMigration() throws Exception {
        String original = json(request("GET", "/api/v1/system", null)).path("installationId").asText();
        context.close();
        startApplication();
        assertEquals(original, json(request("GET", "/api/v1/system", null)).path("installationId").asText());
        assertEquals(5, context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class));
    }

    @Test @Order(99) void databaseOutageRemovesReadinessButNotLiveness() throws Exception {
        DATABASE.stop();
        var readiness = request("GET", "/actuator/health/readiness", null);
        assertEquals(503, readiness.statusCode(), readiness.body());
        assertEquals("DOWN", json(readiness).path("status").asText());
        assertEquals(200, request("GET", "/actuator/health/liveness", null).statusCode());
        assertProblem(request("GET", "/api/v1/system", null), 503, "DATABASE_UNAVAILABLE");
    }

    private static void assertProblem(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode(), response.body());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));
        assertEquals(code, json(response).path("code").asText(), response.body());
        assertEquals(status, json(response).path("status").asInt());
        assertFalse(json(response).path("requestId").asText().isBlank());
    }

    @RestController static class TestRoutes {
        @PostMapping("/test/mutation") Map<String,String> mutate(@Valid @RequestBody Payload body) { return Map.of("name", body.name()); }
        @GetMapping("/test/failure") void failure() { throw new IllegalStateException("sensitive-database-detail"); }
    }
    record Payload(@NotBlank String name) {}
}
