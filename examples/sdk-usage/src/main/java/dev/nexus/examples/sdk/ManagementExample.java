package dev.nexus.examples.sdk;

import static dev.nexus.sdk.NexusClients.MUTATION_HEADER;

import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.nexus.sdk.NexusClients;
import dev.nexus.sdk.generated.ApiException;
import dev.nexus.sdk.generated.api.*;
import dev.nexus.sdk.generated.model.*;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** A standalone consumer of the SDK artifact. No backend classes or database access. */
public final class ManagementExample {
  public static void main(String[] args) throws Exception {
    if (args.length != 3) throw new IllegalArgumentException("Usage: ManagementExample BASE_URL/api/v1 SPEC_FILE RESULT_JSON");
    Path output = Path.of(args[2]);
    Files.deleteIfExists(output); // A failed rerun must not leave a stale success result.
    var client = NexusClients.management(URI.create(args[0]));
    var mapper = client.getObjectMapper();
    var registry = new RegistryApi(client);
    var compatibility = new CompatibilityApi(client);
    var releases = new ReleasesApi(client);
    String suffix = UUID.randomUUID().toString();
    var api = registry.createApi(MUTATION_HEADER, new ApiInput()
        .name("sdk-orders-" + suffix).owner("sdk-example").description("Disposable Java SDK example"));
    var line = registry.createLine(api.getId(), MUTATION_HEADER, new LineInput().name("v1"));
    String original = Files.readString(Path.of(args[1]));
    var baseline = registry.uploadRevision(line.getId(), MUTATION_HEADER,
        new SpecInput().label("1.0.0").specification(original));
    var repeated = registry.uploadRevisionWithHttpInfo(line.getId(), MUTATION_HEADER,
        new SpecInput().label("1.0.0").specification(original));
    require(repeated.getStatusCode() == 200 && baseline.getId().equals(repeated.getData().getId()), "Exact upload retry changed identity");
    var file = registry.downloadSpecification(baseline.getId()).toPath();
    try { require(original.equals(Files.readString(file)), "Downloaded specification bytes changed"); }
    finally { Files.deleteIfExists(file); }
    var consumer = registry.createConsumer(MUTATION_HEADER,
        new ConsumerInput().name("sdk-invoice-" + suffix).owner("finance"));
    var binding = registry.createBinding(MUTATION_HEADER,
        new BindingInput().consumerId(consumer.getId()).lineId(line.getId()));
    require(binding.getRequiredContractId() == null, "An unselected binding should have no required contract");

    var unchanged = compatibility.createAnalysis(MUTATION_HEADER,
        new AnalysisInput().baselineRevisionId(baseline.getId()).candidateRevisionId(baseline.getId()));
    require(unchanged.getStructuralDecision() == AnalysisReport.StructuralDecisionEnum.ALLOW, "Valid self comparison did not pass");
    ObjectNode broken = (ObjectNode) mapper.readTree(original);
    broken.set("paths", mapper.createObjectNode());
    var candidate = registry.uploadRevision(line.getId(), MUTATION_HEADER,
        new SpecInput().label("breaking-candidate").specification(mapper.writeValueAsString(broken)));
    var analysis = compatibility.createAnalysis(MUTATION_HEADER,
        new AnalysisInput().baselineRevisionId(baseline.getId()).candidateRevisionId(candidate.getId()));
    require(analysis.getStatus() == AnalysisReport.StatusEnum.COMPLETE
        && analysis.getStructuralDecision() == AnalysisReport.StructuralDecisionEnum.BLOCK
        && Boolean.FALSE.equals(analysis.getReleaseAuthorized()), "Unsafe analysis did not block");
    require(!analysis.getFindings().isEmpty() && !analysis.getConsumers().isEmpty(), "Missing findings or consumer impact");
    require(analysis.equals(compatibility.downloadAnalysis(analysis.getId())), "Persisted analysis changed");
    require(!compatibility.downloadNativeChangelog(analysis.getId()).isEmpty(), "Missing native changelog");

    // These placeholders intentionally have no real provider evidence; this example must block.
    var release = new ReleaseCandidate().id(UUID.randomUUID()).action(ReleaseCandidate.ActionEnum.RELEASE)
        .providerImageId("sha256:" + "0".repeat(64)).configurationHash("0".repeat(64))
        .surfaces(List.of(new Surface().lineId(line.getId()).revisionId(candidate.getId())
            .analysisIds(List.of(analysis.getId())).verificationIds(List.of())))
        .retireLineIds(List.of());
    var decision = releases.decideRelease(MUTATION_HEADER, release);
    require(decision.getDecision() == ReleaseDecision.DecisionEnum.BLOCK
        && Boolean.FALSE.equals(decision.getActivationCompleted()), "Missing evidence did not block");
    require(decision.equals(releases.decideRelease(MUTATION_HEADER, release)), "Decision retry changed result");
    require(decision.equals(releases.getReleaseDecision(decision.getId())), "Persisted decision changed");
    require(candidate.getId().equals(decision.getManifest().get(line.getId().toString())), "Manifest UUID mapping failed");

    var errors = new LinkedHashMap<String, Object>();
    errors.put("notFound", expect(404, "NOT_FOUND", () -> registry.getApi(UUID.randomUUID())));
    errors.put("invalidInput", expect(400, "INVALID_REQUEST", () -> registry.createApi(MUTATION_HEADER,
        new ApiInput().name("INVALID NAME").owner("sdk").description("invalid"))));
    registry.updateApi(api.getId(), MUTATION_HEADER,
        new ApiUpdate().description("Updated by SDK").owner("sdk-example").expectedRevision(api.getRevision()));
    errors.put("staleRevision", expect(409, "STALE_REVISION", () -> registry.updateApi(api.getId(), MUTATION_HEADER,
        new ApiUpdate().description("stale").owner("sdk-example").expectedRevision(api.getRevision()))));
    errors.put("runnerRequired", expect(403, "RUNNER_REQUIRED", () -> new RunnerApi(client).claimRelease(MUTATION_HEADER,
        new ClaimInput().attemptId(UUID.randomUUID()).decisionId(decision.getId()))));

    var result = new LinkedHashMap<String, Object>();
    result.put("status", "PASS"); result.put("apiId", api.getId()); result.put("lineId", line.getId());
    result.put("baselineRevisionId", baseline.getId()); result.put("candidateRevisionId", candidate.getId());
    result.put("analysis", analysis); result.put("releaseDecision", decision); result.put("errors", errors);
    result.put("downloadExact", true); result.put("idempotentUpload", true); result.put("idempotentDecision", true);
    if (output.toAbsolutePath().getParent() != null) Files.createDirectories(output.toAbsolutePath().getParent());
    mapper.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), result);
    System.out.println("Structural comparison: " + analysis.getStructuralDecision());
    for (var finding : analysis.getFindings()) System.out.println("  " + finding.getRuleId() + ": " + finding.getMessage());
    System.out.println("Release decision: " + decision.getDecision());
    for (var reason : decision.getReasons()) System.out.println("  " + reason.getCode() + ": " + reason.getDetail());
    System.out.println("Expected HTTP errors: 404, 400, 409, 403. Full report: " + output);
  }

  @FunctionalInterface interface Call { void run() throws ApiException; }
  private static Map<String, Object> expect(int status, String code, Call action) throws Exception {
    try { action.run(); } catch (ApiException e) {
      var problem = NexusClients.problem(e).orElseThrow(() -> new IllegalStateException("Expected a structured problem", e));
      require(e.getCode() == status && code.equals(problem.getCode()), "Unexpected HTTP error: " + e.getCode() + "/" + problem.getCode());
      require(problem.getRequestId() != null, "Missing correlation ID");
      return Map.of("status", e.getCode(), "code", problem.getCode(), "requestId", problem.getRequestId());
    }
    throw new IllegalStateException("Expected HTTP " + status);
  }
  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalStateException(message);
  }
}
