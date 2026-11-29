package dev.nexus;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import dev.nexus.contracts.ContractController.VerificationInput;
import dev.nexus.releases.*;
import dev.nexus.specification.SpecProfile;
import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

class ReleaseIntegrationTest {
  static final PostgreSQLContainer DB =
      new PostgreSQLContainer(
          DockerImageName.parse(
                  "postgres@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73")
              .asCompatibleSubstituteFor("postgres"));
  static final String TOKEN = "test-runner-credential-" + "x".repeat(32),
      IMAGE = "sha256:" + "a".repeat(64),
      CONFIG = "b".repeat(64);
  static ConfigurableApplicationContext app;
  static String base;
  static final HttpClient HTTP = HttpClient.newHttpClient();
  UUID api, line, revision, consumer, binding, contract, analysis;
  String pact;

  record Fixture(UUID line, UUID revision, UUID binding, UUID contract, UUID analysis) {}

  @BeforeAll
  static void start() {
    DB.start();
    boot();
  }

  static void boot() {
    app =
        new SpringApplicationBuilder(NexusApplication.class)
            .run(
                "--server.port=0",
                "--nexus.database.url=" + DB.getJdbcUrl(),
                "--nexus.database.user=" + DB.getUsername(),
                "--nexus.database.password=" + DB.getPassword(),
                "--NEXUS_RUNNER_TOKEN=" + TOKEN,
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

  ReleaseService service() {
    return app.getBean(ReleaseService.class);
  }

  JdbcTemplate db() {
    return app.getBean(JdbcTemplate.class);
  }

  static JsonNode request(String method, String path, Object body, int status, boolean trusted)
      throws Exception {
    var b =
        HttpRequest.newBuilder(URI.create(base + "/api/v1" + path))
            .timeout(java.time.Duration.ofSeconds(60))
            .header("X-Nexus-Request", "1")
            .header("Content-Type", "application/json");
    if (trusted) b.header("X-Nexus-Runner", TOKEN);
    var result =
        HTTP.send(
            b.method(
                    method,
                    body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(
                            SpecProfile.JSON.writeValueAsString(body)))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertEquals(status, result.statusCode(), result.body());
    return SpecProfile.JSON.readTree(result.body());
  }

  JsonNode post(String path, Object body, int status) throws Exception {
    return request("POST", path, body, status, true);
  }

  UUID id(JsonNode n) {
    return UUID.fromString(n.path("id").asText());
  }

  @BeforeEach
  void seed() throws Exception {
    db().execute(
            "TRUNCATE registry_api,consumer,release_decision,deployment_slot,registry_event"
                + " CASCADE");
    db().update("INSERT INTO deployment_slot(singleton) VALUES(TRUE)");
    api =
        id(
            post(
                "/apis",
                Map.of("name", "policy-orders", "description", "", "owner", "platform"),
                201));
    consumer = id(post("/consumers", Map.of("name", "policy-consumer", "owner", "finance"), 201));
    Fixture f = fixture("v1");
    line = f.line();
    revision = f.revision();
    binding = f.binding();
    contract = f.contract();
    analysis = f.analysis();
  }

  Fixture fixture(String name) throws Exception {
    UUID l = id(post("/apis/" + api + "/lines", Map.of("name", name), 201));
    UUID r =
        id(
            post(
                "/lines/" + l + "/revisions",
                Map.of("label", "one", "specification", RegistryIntegrationTest.SPEC),
                201));
    UUID b = id(post("/bindings", Map.of("consumerId", consumer, "lineId", l), 201));
    pact = ContractIntegrationTest.PACT.replace("contract-test", "policy-consumer");
    UUID c =
        id(
            post(
                "/contracts",
                Map.of("bindingId", b, "consumerBuild", "c".repeat(64), "pact", pact),
                201));
    post(
        "/bindings/" + b + "/required-contract",
        Map.of("contractId", c, "expectedRevision", 1),
        200);
    UUID a = id(post("/analyses", Map.of("baselineRevisionId", r, "candidateRevisionId", r), 201));
    return new Fixture(l, r, b, c, a);
  }

  Fixture current() {
    return new Fixture(line, revision, binding, contract, analysis);
  }

  VerificationInput evidence(Fixture f, String state) throws Exception {
    String e =
        SpecProfile.JSON.writeValueAsString(
            Map.of(
                "providerName",
                "OrdersProvider",
                "kind",
                "local-pact-verification",
                "pactVersion",
                "4.6.15",
                "providerIdentity",
                IMAGE + "@" + CONFIG,
                "contracts",
                List.of(
                    Map.of(
                        "consumer",
                        "policy-consumer",
                        "sha256",
                        SpecProfile.sha256(pact.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                        "interactions",
                        1)),
                "expectedInteractions",
                1,
                "executedInteractions",
                1,
                "passedInteractions",
                state.equals("PASS") ? 1 : 0,
                "status",
                state,
                "outcomes",
                List.of(
                    Map.of(
                        "consumer",
                        "policy-consumer",
                        "interaction",
                        "reads order",
                        "status",
                        state))));
    return new VerificationInput(f.line(), List.of(f.contract()), IMAGE, CONFIG, e);
  }

  UUID verified(Fixture f, Map<UUID, UUID> manifest, String status) throws Exception {
    return id(
        post(
            "/runner/verifications",
            Map.of("verification", evidence(f, status), "manifest", manifest),
            200));
  }

  ReleaseService.Candidate candidate(List<ReleaseService.Surface> surfaces, List<UUID> retire) {
    return new ReleaseService.Candidate(
        UUID.randomUUID(), "RELEASE", IMAGE, CONFIG, surfaces, retire);
  }

  ReleaseService.Candidate valid() throws Exception {
    UUID v = verified(current(), Map.of(line, revision), "PASS");
    return candidate(
        List.of(new ReleaseService.Surface(line, revision, List.of(analysis), List.of(v))),
        List.of());
  }

  void allow(ReleaseService.Candidate c) {
    assertEquals("ALLOW", service().decide(c).path("decision").asText());
  }

  void blocked(ReleaseService.Candidate c, String reason) {
    var d = service().decide(c);
    assertEquals("BLOCK", d.path("decision").asText());
    assertTrue(d.path("reasons").toString().contains(reason), d.toString());
  }

  UUID activate(ReleaseService.Candidate c) {
    allow(c);
    UUID attempt = UUID.randomUUID();
    var claim = service().claim(attempt, c.id());
    long fence = ((Number) claim.get("fence")).longValue();
    service().transition(attempt, fence, "BEGIN");
    var manifest = new HashMap<UUID, UUID>();
    c.surfaces().forEach(s -> manifest.put(s.lineId(), s.revisionId()));
    assertEquals(
        "SUCCEEDED",
        service()
            .complete(
                attempt,
                new ReleaseService.Observation(
                    fence, c.providerImageId(), c.configurationHash(), manifest, true, false))
            .get("state"));
    return attempt;
  }

  @Test
  void historyListsPersistedDecisionsAndAttemptsWithBoundedPagination() throws Exception {
    var c = valid();
    allow(c);
    UUID attempt = UUID.randomUUID();
    service().claim(attempt, c.id());
    var decisions = request("GET", "/releases/decisions?limit=1&offset=0", null, 200, false);
    assertEquals(c.id().toString(), decisions.get(0).path("id").asText());
    assertEquals("ALLOW", decisions.get(0).path("decision").asText());
    assertEquals(IMAGE, decisions.get(0).path("provider_image_id").asText());
    assertFalse(decisions.get(0).has("report"));
    var attempts = request("GET", "/releases/attempts?limit=1", null, 200, false);
    assertEquals(attempt.toString(), attempts.get(0).path("id").asText());
    assertEquals("RESERVED", attempts.get(0).path("state").asText());
    assertTrue(request("GET", "/releases/decisions?offset=1", null, 200, false).isEmpty());
    for (String route : List.of("decisions", "attempts")) {
      request("GET", "/releases/" + route + "?limit=101", null, 400, false);
      request("GET", "/releases/" + route + "?offset=-1", null, 400, false);
    }
  }

  @Test
  void untrustedSubmissionCannotAuthorizeAndInputsAreIdempotent() throws Exception {
    var input = evidence(current(), "PASS");
    UUID publicId = id(post("/verifications", input, 201));
    blocked(
        candidate(
            List.of(
                new ReleaseService.Surface(line, revision, List.of(analysis), List.of(publicId))),
            List.of()),
        "TRUSTED_CONTRACT_EVIDENCE_REQUIRED");
    request(
        "POST",
        "/runner/verifications",
        Map.of("verification", input, "manifest", Map.of(line, revision)),
        403,
        false);
    var c = valid();
    var first = service().decide(c);
    assertEquals(first, service().decide(c));
    var changed =
        new ReleaseService.Candidate(
            c.id(), "RELEASE", IMAGE, "d".repeat(64), c.surfaces(), List.of());
    assertThrows(dev.nexus.registry.RegistryFailure.class, () -> service().decide(changed));
  }

  @Test
  void missingFailedAndChangedArtifactEvidenceBlocks() throws Exception {
    var c = valid();
    blocked(
        new ReleaseService.Candidate(
            UUID.randomUUID(),
            "RELEASE",
            "sha256:" + "f".repeat(64),
            CONFIG,
            c.surfaces(),
            List.of()),
        "TRUSTED_CONTRACT_EVIDENCE_REQUIRED");
    blocked(
        new ReleaseService.Candidate(
            UUID.randomUUID(), "RELEASE", IMAGE, "d".repeat(64), c.surfaces(), List.of()),
        "TRUSTED_CONTRACT_EVIDENCE_REQUIRED");
    blocked(
        candidate(
            List.of(new ReleaseService.Surface(line, revision, List.of(), List.of())), List.of()),
        "STRUCTURAL_EVIDENCE_REQUIRED");
    UUID failed = verified(current(), Map.of(line, revision), "FAIL");
    blocked(
        candidate(
            List.of(new ReleaseService.Surface(line, revision, List.of(analysis), List.of(failed))),
            List.of()),
        "TRUSTED_CONTRACT_EVIDENCE_REQUIRED");
  }

  @Test
  void registryChangesInvalidateBothDecisionAndVerification() throws Exception {
    var c = valid();
    allow(c);
    post(
        "/lines/" + line + "/revisions",
        Map.of("label", "two", "specification", RegistryIntegrationTest.SPEC + " "),
        201);
    var e =
        assertThrows(
            dev.nexus.registry.RegistryFailure.class,
            () -> service().claim(UUID.randomUUID(), c.id()));
    assertEquals("STALE_DECISION", e.code);
    blocked(candidate(c.surfaces(), List.of()), "TRUSTED_CONTRACT_EVIDENCE_REQUIRED");
  }

  @Test
  void exactlyOneConcurrentClaimWinsAndFenceProtectsTransitions() throws Exception {
    var c = valid();
    allow(c);
    var executor = Executors.newFixedThreadPool(2);
    try {
      var calls =
          List.<Callable<Object>>of(
              () -> {
                try {
                  return service().claim(UUID.randomUUID(), c.id());
                } catch (dev.nexus.registry.RegistryFailure e) {
                  return e.code;
                }
              },
              () -> {
                try {
                  return service().claim(UUID.randomUUID(), c.id());
                } catch (dev.nexus.registry.RegistryFailure e) {
                  return e.code;
                }
              });
      var results = executor.invokeAll(calls);
      int wins = 0;
      for (var result : results) if (result.get() instanceof Map) wins++;
      assertEquals(1, wins);
    } finally {
      executor.shutdownNow();
    }
    UUID owner = (UUID) service().deployment().get("reserved_attempt");
    long fence = ((Number) service().attempt(owner).get("fence")).longValue();
    assertThrows(
        dev.nexus.registry.RegistryFailure.class,
        () -> service().transition(owner, fence + 1, "BEGIN"));
    request(
        "PATCH",
        "/apis/" + api,
        Map.of("description", "frozen", "owner", "platform", "expectedRevision", 0),
        409,
        true);
    assertEquals("CANCELLED", service().transition(owner, fence, "CANCEL").get("state"));
    assertEquals("CANCELLED", service().transition(owner, fence, "CANCEL").get("state"));
  }

  @Test
  void failedActivationNeverPublishesAndRecoveryMustBeExplicit() throws Exception {
    var c = valid();
    allow(c);
    UUID attempt = UUID.randomUUID();
    long fence = ((Number) service().claim(attempt, c.id()).get("fence")).longValue();
    service().transition(attempt, fence, "BEGIN");
    var bad =
        new ReleaseService.Observation(fence, IMAGE, CONFIG, Map.of(line, revision), false, false);
    assertEquals("RECOVERY_REQUIRED", service().complete(attempt, bad).get("state"));
    assertEquals("RECOVERY_REQUIRED", service().complete(attempt, bad).get("state"));
    assertEquals(0, db().queryForObject("SELECT count(*) FROM published_revision", Integer.class));
    assertEquals(
        "DRAFT", db().queryForObject("SELECT status FROM api_line WHERE id=?", String.class, line));
    assertThrows(
        dev.nexus.registry.RegistryFailure.class, () -> service().claim(UUID.randomUUID(), c.id()));
    assertEquals(
        "RECOVERED",
        service()
            .recover(attempt, new ReleaseService.Observation(fence, "", "", Map.of(), false, true))
            .get("state"));
    assertNull(service().deployment().get("reserved_attempt"));
  }

  @Test
  void successPublishesAllBaselinesAndBrokenReplacementBlocks() throws Exception {
    activate(valid());
    UUID broken =
        id(
            post(
                "/lines/" + line + "/revisions",
                Map.of(
                    "label",
                    "removed",
                    "specification",
                    "{\"openapi\":\"3.0.3\",\"info\":{\"title\":\"Orders\",\"version\":\"2\"},\"paths\":{}}"),
                201));
    UUID diff =
        id(
            post(
                "/analyses",
                Map.of("baselineRevisionId", revision, "candidateRevisionId", broken),
                201));
    UUID v = verified(current(), Map.of(line, broken), "PASS");
    blocked(
        candidate(
            List.of(new ReleaseService.Surface(line, broken, List.of(diff), List.of(v))),
            List.of()),
        "STRUCTURAL_EVIDENCE_REQUIRED");
    assertEquals(1, db().queryForObject("SELECT count(*) FROM published_revision", Integer.class));
  }

  @Test
  void coexistenceCannotOmitRetainedLineAndMigrationKeepsProtection() throws Exception {
    activate(valid());
    Fixture next = fixture("v2");
    request(
        "PATCH",
        "/bindings/" + binding + "/status",
        Map.of("status", "MIGRATING", "expectedRevision", 2),
        200,
        true);
    UUID v2Only = verified(next, Map.of(next.line(), next.revision()), "PASS");
    blocked(
        candidate(
            List.of(
                new ReleaseService.Surface(
                    next.line(), next.revision(), List.of(next.analysis()), List.of(v2Only))),
            List.of()),
        "OMITTED_SUPPORTED_LINE");
    var manifest = Map.of(line, revision, next.line(), next.revision());
    UUID oldV = verified(current(), manifest, "PASS"), newV = verified(next, manifest, "PASS");
    var combined =
        candidate(
            List.of(
                new ReleaseService.Surface(line, revision, List.of(analysis), List.of(oldV)),
                new ReleaseService.Surface(
                    next.line(), next.revision(), List.of(next.analysis()), List.of(newV))),
            List.of());
    activate(combined);
    assertEquals("RETIRED", service().migrate(binding, next.binding(), 3, 2).get("status"));
    UUID targetV = verified(next, Map.of(next.line(), next.revision()), "PASS");
    var retirement =
        candidate(
            List.of(
                new ReleaseService.Surface(
                    next.line(), next.revision(), List.of(next.analysis()), List.of(targetV))),
            List.of(line));
    activate(retirement);
    assertEquals(
        "RETIRED",
        db().queryForObject("SELECT status FROM api_line WHERE id=?", String.class, line));
  }

  @Test
  void retirementAndContractReplacementCannotDropProtectedConsumers() throws Exception {
    activate(valid());
    blocked(candidate(List.of(), List.of(line)), "PROTECTED_CONSUMERS");
    UUID c2 =
        id(
            post(
                "/contracts",
                Map.of("bindingId", binding, "consumerBuild", "d".repeat(64), "pact", pact + " "),
                201));
    post(
        "/bindings/" + binding + "/required-contract",
        Map.of("contractId", c2, "expectedRevision", 3),
        409);
  }

  @Test
  void restoreNeedsFreshEvidenceAndJournalSurvivesRestart() throws Exception {
    var initial = valid();
    activate(initial);
    var oldRestore =
        new ReleaseService.Candidate(
            UUID.randomUUID(), "RESTORE", IMAGE, CONFIG, initial.surfaces(), List.of());
    blocked(oldRestore, "TRUSTED_CONTRACT_EVIDENCE_REQUIRED");
    var fresh = valid();
    var restore =
        new ReleaseService.Candidate(
            UUID.randomUUID(), "RESTORE", IMAGE, CONFIG, fresh.surfaces(), List.of());
    UUID attempt = activate(restore);
    var before = service().attempt(attempt);
    app.close();
    boot();
    assertEquals(before, service().attempt(attempt));
    assertEquals(3, service().events(attempt).size());
  }

  @Test
  void interruptedReplacementRequiresExactPreviousDeploymentAfterRestart() throws Exception {
    UUID previous = activate(valid());
    var next = valid();
    allow(next);
    UUID attempt = UUID.randomUUID();
    long fence = ((Number) service().claim(attempt, next.id()).get("fence")).longValue();
    service().transition(attempt, fence, "BEGIN");
    app.close();
    boot();
    assertEquals("ACTIVATING", service().attempt(attempt).get("state"));
    assertEquals(attempt, service().deployment().get("reserved_attempt"));
    assertEquals(previous, service().deployment().get("active_attempt"));
    var mismatch = new ReleaseService.Observation(fence, "", "", Map.of(), false, true);
    var error =
        assertThrows(
            dev.nexus.registry.RegistryFailure.class, () -> service().recover(attempt, mismatch));
    assertEquals("RECOVERY_MISMATCH", error.code);
    assertEquals(attempt, service().deployment().get("reserved_attempt"));
    var restored =
        new ReleaseService.Observation(fence, IMAGE, CONFIG, Map.of(line, revision), true, false);
    assertEquals("RECOVERED", service().recover(attempt, restored).get("state"));
    assertEquals("RECOVERED", service().recover(attempt, restored).get("state"));
    assertEquals(previous, service().deployment().get("active_attempt"));
    assertNull(service().deployment().get("reserved_attempt"));
    assertEquals(1, db().queryForObject("SELECT count(*) FROM published_revision", Integer.class));
  }

  @Test
  void deprecationInvalidatesOldDecisionsAndKeepsConsumerProtection() throws Exception {
    activate(valid());
    var candidate = valid();
    allow(candidate);
    long expected =
        db().queryForObject("SELECT revision FROM api_line WHERE id=?", Long.class, line);
    post("/lines/" + line + "/deprecate", Map.of("expectedRevision", expected), 200);
    assertEquals(
        "DEPRECATED",
        db().queryForObject("SELECT status FROM api_line WHERE id=?", String.class, line));
    var error =
        assertThrows(
            dev.nexus.registry.RegistryFailure.class,
            () -> service().claim(UUID.randomUUID(), candidate.id()));
    assertEquals("STALE_DECISION", error.code);
    blocked(candidate(List.of(), List.of()), "OMITTED_SUPPORTED_LINE");
    blocked(candidate(List.of(), List.of(line)), "PROTECTED_CONSUMERS");
    activate(valid());
    assertEquals(
        "DEPRECATED",
        db().queryForObject("SELECT status FROM api_line WHERE id=?", String.class, line));
  }

  @Test
  void missingSelectedContractAndUnknownRestoreCannotPass() throws Exception {
    var c = valid();
    blocked(
        new ReleaseService.Candidate(
            UUID.randomUUID(), "RESTORE", IMAGE, CONFIG, c.surfaces(), List.of()),
        "UNKNOWN_RESTORE_ARTIFACT");
    UUID other = id(post("/consumers", Map.of("name", "unselected", "owner", "owner"), 201));
    post("/bindings", Map.of("consumerId", other, "lineId", line), 201);
    blocked(candidate(c.surfaces(), List.of()), "CONTRACT_NOT_SELECTED");
  }

  @Test
  void everyPublishedBaselineRemainsRequiredAndPolicyMismatchBlocks() throws Exception {
    activate(valid());
    UUID next =
        id(
            post(
                "/lines/" + line + "/revisions",
                Map.of("label", "two", "specification", RegistryIntegrationTest.SPEC + " "),
                201));
    UUID forward =
        id(
            post(
                "/analyses",
                Map.of("baselineRevisionId", revision, "candidateRevisionId", next),
                201));
    UUID proof = verified(current(), Map.of(line, next), "PASS");
    activate(
        candidate(
            List.of(new ReleaseService.Surface(line, next, List.of(forward), List.of(proof))),
            List.of()));
    UUID self =
        id(post("/analyses", Map.of("baselineRevisionId", next, "candidateRevisionId", next), 201));
    UUID fresh = verified(current(), Map.of(line, next), "PASS");
    blocked(
        candidate(
            List.of(new ReleaseService.Surface(line, next, List.of(self), List.of(fresh))),
            List.of()),
        "STRUCTURAL_EVIDENCE_REQUIRED");
    assertEquals(2, db().queryForObject("SELECT count(*) FROM published_revision", Integer.class));
    UUID oldPolicy = UUID.randomUUID();
    db().update(
            "INSERT INTO"
                + " compatibility_analysis(id,baseline_id,candidate_id,status,decision,report,raw_changelog)"
                + " SELECT"
                + " ?,baseline_id,candidate_id,status,decision,jsonb_set(report,'{policyVersion}','\"obsolete\"'),raw_changelog"
                + " FROM compatibility_analysis WHERE id=?",
            oldPolicy,
            forward);
    blocked(
        candidate(
            List.of(
                new ReleaseService.Surface(line, next, List.of(oldPolicy, self), List.of(fresh))),
            List.of()),
        "STRUCTURAL_EVIDENCE_REQUIRED");
  }

  @Test
  void evaluationMetricsCountBlockedRetriesAndErrorsWithoutAuthorizingRelease() {
    var meters = app.getBean(io.micrometer.core.instrument.MeterRegistry.class);
    long before =
        meters.find("nexus.release.evaluation").tag("outcome", "BLOCK").timer() == null
            ? 0
            : meters.get("nexus.release.evaluation").tag("outcome", "BLOCK").timer().count();
    var input =
        new ReleaseService.Candidate(
            UUID.randomUUID(), "RELEASE", IMAGE, CONFIG, List.of(), List.of());
    assertEquals("BLOCK", service().decide(input).path("decision").asText());
    assertEquals("BLOCK", service().decide(input).path("decision").asText());
    assertEquals(
        before + 2, meters.get("nexus.release.evaluation").tag("outcome", "BLOCK").timer().count());
    assertThrows(
        dev.nexus.registry.RegistryFailure.class,
        () ->
            service()
                .decide(
                    new ReleaseService.Candidate(
                        input.id(), "RESTORE", IMAGE, CONFIG, List.of(), List.of())));
    assertTrue(meters.get("nexus.release.evaluation").tag("outcome", "ERROR").timer().count() > 0);
  }
}
