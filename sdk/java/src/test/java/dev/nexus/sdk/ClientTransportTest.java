package dev.nexus.sdk;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import dev.nexus.sdk.generated.*;
import dev.nexus.sdk.generated.api.*;
import dev.nexus.sdk.generated.model.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;

class ClientTransportTest {
  HttpServer server;
  URI base;
  record Request(String method, String path, String body, String length, String mutation, String token) {}
  AtomicReference<Request> request = new AtomicReference<>();
  int status = 200;
  String response = "{}";
  @BeforeEach void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      var headers = exchange.getRequestHeaders();
      request.set(new Request(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
          new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
          headers.getFirst("Content-Length"), headers.getFirst("X-Nexus-Request"), headers.getFirst("X-Nexus-Runner")));
      byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.getResponseHeaders().add("X-Request-Id", "sdk-wire-check");
      exchange.sendResponseHeaders(status, bytes.length);
      try (var body = exchange.getResponseBody()) { body.write(bytes); }
    });
    server.start();
    base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1");
  }
  @AfterEach void stop() { server.stop(0); }

  @Test void sendsFixedLengthUnicodeJsonAndReadsForwardCompatibleResponse() throws Exception {
    UUID id = UUID.randomUUID();
    response = "{\"id\":\""+id+"\",\"created_at\":\"2026-11-28T12:00:00Z\",\"future_field\":true}";
    var result = new RegistryApi(NexusClients.management(base)).createApiWithHttpInfo("1",
        new ApiInput().name("orders").owner("équipe").description("管理"));
    assertEquals(id, result.getData().getId());
    assertNotNull(result.getData().getCreatedAt());
    assertEquals("POST", request.get().method());
    assertEquals("/api/v1/apis", request.get().path());
    assertEquals("1", request.get().mutation());
    assertEquals(request.get().body().getBytes(StandardCharsets.UTF_8).length, Integer.parseInt(request.get().length()));
    assertTrue(request.get().body().contains("équipe"));
    assertNull(request.get().token());
  }

  @Test void preservesHttpStatusBodyAndHeadersAndParsesProblems() {
    status = 409;
    response = "{\"status\":409,\"code\":\"STALE_REVISION\",\"requestId\":\"sdk-wire-check\"}";
    var error = assertThrows(ApiException.class, () -> new RegistryApi(NexusClients.management(base)).getApi(UUID.randomUUID()));
    assertEquals(409, error.getCode());
    assertEquals(response, error.getResponseBody());
    assertEquals(List.of("sdk-wire-check"), error.getResponseHeaders().allValues("x-request-id"));
    assertEquals("STALE_REVISION", NexusClients.problem(error).orElseThrow().getCode());
    assertTrue(NexusClients.problem(new ApiException(502, "proxy failure", java.net.http.HttpHeaders.of(Map.of(), (k, v) -> true), "<html>bad gateway</html>")).isEmpty());
  }

  @Test void runnerCredentialIsExplicitScopedAndNeverFollowsRedirects() throws Exception {
    String token = "sdk-test-" + "x".repeat(40);
    var client = NexusClients.runner(base, token);
    new RunnerApi(client).claimRelease("1", new ClaimInput().attemptId(UUID.randomUUID()).decisionId(UUID.randomUUID()));
    assertEquals(token, request.get().token());
    new RegistryApi(client).getApi(UUID.randomUUID());
    assertNull(request.get().token());
    client.updateBaseUri("http://localhost:" + server.getAddress().getPort() + "/api/v1");
    assertThrows(IllegalStateException.class, () -> new RunnerApi(client).claimRelease("1",
        new ClaimInput().attemptId(UUID.randomUUID()).decisionId(UUID.randomUUID())));
    assertEquals(java.net.http.HttpClient.Redirect.NEVER, client.getHttpClient().followRedirects());
  }

  @Test void unknownDecisionAndBindingStatusNeverBecomeAllowOrActive() throws Exception {
    var mapper = NexusClients.management(base).getObjectMapper();
    var decision = mapper.readValue("{\"decision\":\"FUTURE_POLICY\",\"futureField\":42}", ReleaseDecision.class);
    assertEquals(ReleaseDecision.DecisionEnum.UNKNOWN_DEFAULT_OPEN_API, decision.getDecision());
    assertNotEquals(ReleaseDecision.DecisionEnum.ALLOW, decision.getDecision());
    var binding = mapper.readValue("{\"status\":\"FUTURE_STATE\",\"required_contract_id\":null}", Binding.class);
    assertEquals(Binding.StatusEnum.UNKNOWN_DEFAULT_OPEN_API, binding.getStatus());
    assertNull(binding.getRequiredContractId());
  }

  @Test void downloadsExactOriginalBytes() throws Exception {
    response = "openapi: 3.0.3\n# café\n";
    var file = new RegistryApi(NexusClients.management(base)).downloadSpecification(UUID.randomUUID()).toPath();
    try { assertArrayEquals(response.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file)); }
    finally { Files.deleteIfExists(file); }
  }

  @Test void rejectsAmbiguousDestinationsAndInvalidTimeoutsOrCredentials() {
    for (String value : List.of("/api/v1", "ftp://localhost/api/v1", "http://u:p@localhost/api/v1",
        "http://localhost/api/v1?token=x", "http://localhost/api/v1#fragment", "http://localhost/api/v1/")) {
      assertThrows(IllegalArgumentException.class, () -> NexusClients.management(URI.create(value)));
    }
    assertThrows(IllegalArgumentException.class, () -> NexusClients.management(base, Duration.ZERO, Duration.ofSeconds(1)));
    assertThrows(IllegalArgumentException.class, () -> NexusClients.runner(base, "short"));
    assertThrows(IllegalArgumentException.class, () -> NexusClients.runner(base, "x".repeat(32)+"\r\ninjected"));
  }
}
