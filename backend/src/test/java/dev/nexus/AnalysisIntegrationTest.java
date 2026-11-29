package dev.nexus;

import static org.junit.jupiter.api.Assertions.*;

import dev.nexus.compatibility.AnalysisService;
import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AnalysisIntegrationTest {
  static final PostgreSQLContainer DB =
      new PostgreSQLContainer(
          DockerImageName.parse(
                  "postgres@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73")
              .asCompatibleSubstituteFor("postgres"));
  static final JsonMapper JSON = JsonMapper.builder().build();
  static final HttpClient HTTP = HttpClient.newHttpClient();
  static ConfigurableApplicationContext app;
  static String base, api, line, baseline, candidate, reportId, consumerId;

  @BeforeAll
  static void start() throws Exception {
    DB.start();
    boot();
    api =
        id(
            post(
                "/apis",
                Map.of("name", "orders-analysis", "owner", "platform", "description", "")));
    line = id(post("/apis/" + api + "/lines", Map.of("name", "v1")));
    baseline =
        id(
            post(
                "/lines/" + line + "/revisions",
                Map.of("label", "1", "specification", RegistryIntegrationTest.SPEC)));
    candidate =
        id(
            post(
                "/lines/" + line + "/revisions",
                Map.of(
                    "label",
                    "2",
                    "specification",
                    "{\"openapi\":\"3.0.3\",\"info\":{\"title\":\"Orders\",\"version\":\"2\"},\"paths\":{}}")));
    consumerId = id(post("/consumers", Map.of("name", "invoice-analysis", "owner", "finance")));
    var binding = id(post("/bindings", Map.of("consumerId", consumerId, "lineId", line)));
    call(
        "PATCH",
        "/bindings/" + binding + "/status",
        Map.of("status", "MIGRATING", "expectedRevision", 0),
        200);
  }

  static void boot() {
    app =
        new SpringApplicationBuilder(NexusApplication.class)
            .run(
                "--server.port=0",
                "--nexus.database.url=" + DB.getJdbcUrl(),
                "--nexus.database.user=" + DB.getUsername(),
                "--nexus.database.password=" + DB.getPassword(),
                "--NEXUS_OASDIFF_PATH="
                    + Path.of("../work/toolchains/oasdiff/oasdiff").toAbsolutePath());
    base =
        "http://127.0.0.1:" + ((ServletWebServerApplicationContext) app).getWebServer().getPort();
  }

  @AfterAll
  static void stop() {
    if (app != null) app.close();
    DB.stop();
  }

  static JsonNode call(String method, String path, Object body, int status) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create(base + "/api/v1" + path))
            .timeout(java.time.Duration.ofSeconds(60))
            .header("X-Nexus-Request", "1")
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
            .build();
    var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    assertEquals(status, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  static JsonNode post(String path, Object body) throws Exception {
    return call("POST", path, body, 201);
  }

  static String id(JsonNode node) {
    return node.path("id").asText();
  }

  static JsonNode analyze(String from, String to) throws Exception {
    return post("/analyses", Map.of("baselineRevisionId", from, "candidateRevisionId", to));
  }

  @Test
  @Order(1)
  void realBreakingReportRetainsNativeFindingsAndMigratingConsumer() throws Exception {
    var report = analyze(baseline, candidate);
    reportId = id(report);
    assertEquals("COMPLETE", report.path("status").asText());
    assertEquals("BLOCK", report.path("structuralDecision").asText());
    assertFalse(report.path("releaseAuthorized").asBoolean());
    var finding =
        java.util.stream.StreamSupport.stream(report.path("findings").spliterator(), false)
            .filter(f -> f.path("ruleId").asText().equals("api-path-removed-without-deprecation"))
            .findFirst()
            .orElseThrow();
    assertEquals("api-path-removed-without-deprecation", finding.path("ruleId").asText());
    assertEquals("/orders", finding.path("path").asText());
    assertTrue(finding.path("blocking").asBoolean());
    assertTrue(finding.path("guidance").asText().contains("Retain"));
    var consumer = report.path("consumers").get(0);
    assertEquals("MIGRATING", consumer.path("status").asText());
    assertEquals("POTENTIALLY_AFFECTED", consumer.path("assessment").asText());
    assertEquals("NOT_VERIFIED", consumer.path("contractVerification").asText());
    var raw = call("GET", "/analyses/" + reportId + "/raw", null, 200);
    assertTrue(raw.isArray());
    assertTrue(
        java.util.stream.StreamSupport.stream(raw.spliterator(), false)
            .anyMatch(f -> f.path("id").asText().equals("api-path-removed-without-deprecation")));
    assertEquals(report, call("GET", "/analyses/" + reportId + "/report", null, 200));
    assertThrows(
        org.springframework.dao.DataAccessException.class,
        () ->
            app.getBean(JdbcTemplate.class)
                .update(
                    "DELETE FROM compatibility_analysis WHERE id=?", UUID.fromString(reportId)));
  }

  @Test
  @Order(2)
  void deterministicFindingsAndImmutableConsumerSnapshot() throws Exception {
    var before = call("GET", "/analyses/" + reportId, null, 200);
    var repeated = analyze(baseline, candidate);
    for (String key :
        List.of(
            "findings",
            "baselineAnalysisHash",
            "candidateAnalysisHash",
            "policyVersion",
            "normalizationVersion",
            "adviceVersion")) assertEquals(before.path(key), repeated.path(key));
    var extra =
        id(post("/consumers", Map.of("name", "fulfillment-analysis", "owner", "warehouse")));
    post("/bindings", Map.of("consumerId", extra, "lineId", line));
    assertEquals(1, call("GET", "/analyses/" + reportId, null, 200).path("consumers").size());
    assertEquals(2, analyze(baseline, candidate).path("consumers").size());
  }

  @Test
  @Order(3)
  void unchangedIsStructuralAllowButNeverReleasePermission() throws Exception {
    var report = analyze(baseline, baseline);
    assertEquals("ALLOW", report.path("structuralDecision").asText());
    assertEquals(0, report.path("findings").size());
    assertFalse(report.path("releaseAuthorized").asBoolean());
    assertEquals(
        "NO_STRUCTURAL_FINDINGS", report.path("consumers").get(0).path("assessment").asText());
    assertTrue(call("GET", "/analyses/" + id(report) + "/raw", null, 200).isEmpty());
  }

  @Test
  @Order(4)
  void missingEnginePersistsErrorWithoutAnEmptySuccessfulReport() throws Exception {
    var service =
        new AnalysisService(
            app.getBean(JdbcTemplate.class),
            "/missing/oasdiff",
            app.getBean(io.micrometer.core.instrument.MeterRegistry.class));
    var report = service.analyze(UUID.fromString(baseline), UUID.fromString(candidate));
    assertEquals("ERROR", report.path("status").asText());
    assertEquals("ERROR", report.path("structuralDecision").asText());
    assertEquals("NOT_ASSESSED", report.path("consumers").get(0).path("assessment").asText());
    assertFalse(report.path("rawReportAvailable").asBoolean());
    assertFalse(report.toString().contains("/missing/oasdiff"));
    assertEquals(report, call("GET", "/analyses/" + id(report), null, 200));
    call("GET", "/analyses/" + id(report) + "/raw", null, 409);
  }

  @Test
  @Order(5)
  void selectionValidationAndBoundedListing() throws Exception {
    call("POST", "/analyses", Map.of("baselineRevisionId", baseline), 400);
    call(
        "POST",
        "/analyses",
        Map.of("baselineRevisionId", baseline, "candidateRevisionId", UUID.randomUUID()),
        404);
    var otherApi =
        id(
            post(
                "/apis",
                Map.of("name", "unrelated-analysis", "owner", "platform", "description", "")));
    var otherLine = id(post("/apis/" + otherApi + "/lines", Map.of("name", "v1")));
    var other =
        id(
            post(
                "/lines/" + otherLine + "/revisions",
                Map.of("label", "1", "specification", RegistryIntegrationTest.SPEC)));
    call(
        "POST",
        "/analyses",
        Map.of("baselineRevisionId", baseline, "candidateRevisionId", other),
        422);
    call("GET", "/revisions/" + baseline + "/analyses?limit=101", null, 400);
    assertEquals(1, call("GET", "/revisions/" + baseline + "/analyses?limit=1", null, 200).size());
    var newLine = id(post("/apis/" + api + "/lines", Map.of("name", "v2")));
    var newRevision =
        id(
            post(
                "/lines/" + newLine + "/revisions",
                Map.of("label", "1", "specification", RegistryIntegrationTest.SPEC)));
    assertEquals(
        "CROSS_LINE_MIGRATION", analyze(baseline, newRevision).path("comparisonKind").asText());
  }

  @Test
  @Order(6)
  void reportSurvivesRestart() throws Exception {
    var before = call("GET", "/analyses/" + reportId, null, 200);
    app.close();
    boot();
    assertEquals(before, call("GET", "/analyses/" + reportId, null, 200));
  }

  @Test
  @Order(7)
  void metricsObserveOutcomesWithoutResourceIdentityLabels() throws Exception {
    analyze(baseline, candidate);
    analyze(baseline, baseline);
    var registry = app.getBean(io.micrometer.core.instrument.MeterRegistry.class);
    assertTrue(registry.get("nexus.analysis").tag("outcome", "BLOCK").timer().count() > 0);
    assertTrue(registry.get("nexus.analysis").tag("outcome", "ALLOW").timer().count() > 0);
    var response =
        HTTP.send(
            HttpRequest.newBuilder(URI.create(base + "/actuator/prometheus")).build(),
            HttpResponse.BodyHandlers.ofString());
    assertEquals(200, response.statusCode());
    assertTrue(response.body().contains("nexus_compatibility_seconds_bucket"));
    assertFalse(response.body().contains(baseline));
    assertFalse(response.body().contains(candidate));
  }
}
