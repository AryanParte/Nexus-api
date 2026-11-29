package dev.nexus.examples.provider;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;

class TelemetryHttpTest {
  final HttpClient http = HttpClient.newHttpClient();

  HttpResponse<String> get(String base, String path, String scenario) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create(base + path))
            .header("X-Request-Id", "telemetry_test")
            .header("X-Nexus-Demo", scenario)
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void controlsAreOptInAndVersionResponsesCoexist() throws Exception {
    try (var app =
        new SpringApplicationBuilder(ProviderApplication.class)
            .run("--server.port=0", "--orders.demo-controls=false")) {
      String base =
          "http://127.0.0.1:" + ((ServletWebServerApplicationContext) app).getWebServer().getPort();
      var v1 = get(base, "/v1/orders/42", "error");
      var v2 = get(base, "/v2/orders/42", "error");
      assertEquals(200, v1.statusCode());
      assertTrue(v1.body().contains("totalCents"));
      assertEquals(200, v2.statusCode());
      assertTrue(v2.body().contains("12.99"));
      assertFalse(v2.body().contains("totalCents"));
      assertEquals("telemetry_test", v2.headers().firstValue("X-Request-Id").orElseThrow());
      assertEquals(404, get(base, "/actuator/env", "").statusCode());
    }
  }

  @Test
  void measuredErrorsAndSlowResponsesUseFiniteLabels() throws Exception {
    try (var app =
        new SpringApplicationBuilder(ProviderApplication.class)
            .run("--server.port=0", "--orders.demo-controls=true")) {
      String base =
          "http://127.0.0.1:" + ((ServletWebServerApplicationContext) app).getWebServer().getPort();
      assertEquals(503, get(base, "/v1/orders/42", "error").statusCode());
      long start = System.nanoTime();
      assertEquals(200, get(base, "/v2/orders/42", "slow").statusCode());
      assertTrue((System.nanoTime() - start) / 1_000_000 >= 100);
      for (int i = 0; i < 25; i++)
        assertEquals(404, get(base, "/v1/orders/unique-secret-" + i, "").statusCode());
      String metrics = get(base, "/actuator/prometheus", "").body();
      assertTrue(metrics.contains("nexus_provider_requests_seconds_bucket"));
      assertTrue(metrics.contains("api_version=\"v2\""));
      assertTrue(metrics.contains("outcome=\"SERVER_ERROR\""));
      assertFalse(metrics.contains("unique-secret"));
      assertFalse(metrics.contains("telemetry_test"));
      assertFalse(metrics.contains("/v1/orders/42"));
      var registry = app.getBean(io.micrometer.core.instrument.MeterRegistry.class);
      assertEquals(
          1,
          registry
              .get("nexus.provider.requests")
              .tags("api_version", "v1", "outcome", "SERVER_ERROR")
              .timer()
              .count());
      assertEquals(
          25,
          registry
              .get("nexus.provider.requests")
              .tags("api_version", "v1", "outcome", "CLIENT_ERROR")
              .timer()
              .count());
    }
  }

  @Test
  void untrustedCorrelationIdIsReplaced() throws Exception {
    try (var app = new SpringApplicationBuilder(ProviderApplication.class).run("--server.port=0")) {
      String base =
          "http://127.0.0.1:" + ((ServletWebServerApplicationContext) app).getWebServer().getPort();
      var response =
          http.send(
              HttpRequest.newBuilder(URI.create(base + "/health"))
                  .header("X-Request-Id", "invalid value <tag>")
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertDoesNotThrow(
          () ->
              java.util.UUID.fromString(
                  response.headers().firstValue("X-Request-Id").orElseThrow()));
    }
  }

  @Test
  void managedProfilesExposeExactlyTheirDeclaredVersionRoutes() throws Exception {
    String line = java.util.UUID.randomUUID().toString(),
        revision = java.util.UUID.randomUUID().toString();
    String manifest =
        "{\"v1\":{\"lineId\":\""
            + line
            + "\",\"revisionId\":\""
            + revision
            + "\",\"sha256\":\""
            + "a".repeat(64)
            + "\"}}";
    try (var app =
        new SpringApplicationBuilder(ProviderApplication.class)
            .run(
                "--server.port=0",
                "--orders.release.profile=v1",
                "--orders.release.manifest=" + manifest)) {
      String base =
          "http://127.0.0.1:" + ((ServletWebServerApplicationContext) app).getWebServer().getPort();
      assertEquals(200, get(base, "/v1/orders/42", "").statusCode());
      assertEquals(404, get(base, "/v2/orders/42", "").statusCode());
      assertEquals(404, get(base, "/orders/42", "").statusCode());
      assertTrue(get(base, "/__nexus/release", "").body().contains(revision));
    }
    assertThrows(IllegalArgumentException.class, () -> new ReleaseProfile("coexist", manifest));
    assertThrows(IllegalArgumentException.class, () -> new ReleaseProfile("all", manifest));
    assertThrows(IllegalArgumentException.class, () -> new ReleaseProfile("v1", ""));
  }
}
