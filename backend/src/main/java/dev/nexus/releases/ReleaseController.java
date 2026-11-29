package dev.nexus.releases;

import dev.nexus.contracts.ContractController.VerificationInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ReleaseController {
  private final ReleaseService service;
  private final RunnerAuthorization auth;

  public ReleaseController(ReleaseService service, RunnerAuthorization auth) {
    this.service = service;
    this.auth = auth;
  }

  public record TrustedEvidence(
      @NotNull @Valid VerificationInput verification,
      @NotNull @Size(min = 1, max = 20) Map<@NotNull UUID, @NotNull UUID> manifest) {}

  public record Selection(@NotNull UUID contractId, @NotNull @Min(0) Long expectedRevision) {}

  public record Claim(@NotNull UUID attemptId, @NotNull UUID decisionId) {}

  public record Fence(@Positive long fence) {}

  public record Revision(@NotNull @Min(0) Long expectedRevision) {}

  public record Migration(
      @NotNull UUID targetBindingId,
      @NotNull @Min(0) Long expectedSourceRevision,
      @NotNull @Min(0) Long expectedTargetRevision) {}

  @PostMapping("/runner/verifications")
  public Map<String, Object> evidence(
      @RequestHeader(value = "X-Nexus-Runner", required = false) String token,
      @Valid @RequestBody TrustedEvidence input) {
    auth.require(token);
    return service.trust(input.verification(), input.manifest());
  }

  @PostMapping("/bindings/{id}/required-contract")
  public Map<String, Object> select(@PathVariable UUID id, @Valid @RequestBody Selection input) {
    return service.select(id, input.contractId(), input.expectedRevision());
  }

  @PostMapping(value = "/releases/decisions", produces = "application/json")
  public String decide(@Valid @RequestBody ReleaseService.Candidate input) {
    return service.decide(input).toString();
  }

  @GetMapping("/releases/decisions")
  public List<Map<String, Object>> decisions(
      @RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset) {
    return service.history(false, limit, offset);
  }

  @GetMapping("/releases/attempts")
  public List<Map<String, Object>> attempts(
      @RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset) {
    return service.history(true, limit, offset);
  }

  @GetMapping(value = "/releases/decisions/{id}", produces = "application/json")
  public String decision(@PathVariable UUID id) {
    return service.decision(id);
  }

  @GetMapping("/releases/deployment")
  public Map<String, Object> deployment() {
    return service.deployment();
  }

  @PostMapping("/runner/releases/claims")
  public Map<String, Object> claim(
      @RequestHeader(value = "X-Nexus-Runner", required = false) String token,
      @Valid @RequestBody Claim input) {
    auth.require(token);
    return service.claim(input.attemptId(), input.decisionId());
  }

  @GetMapping("/releases/attempts/{id}")
  public Map<String, Object> attempt(@PathVariable UUID id) {
    return service.attempt(id);
  }

  @GetMapping("/releases/attempts/{id}/events")
  public List<Map<String, Object>> events(@PathVariable UUID id) {
    return service.events(id);
  }

  @PostMapping("/runner/releases/attempts/{id}/begin")
  public Map<String, Object> begin(
      @PathVariable UUID id,
      @RequestHeader(value = "X-Nexus-Runner", required = false) String token,
      @Valid @RequestBody Fence input) {
    auth.require(token);
    return service.transition(id, input.fence(), "BEGIN");
  }

  @PostMapping("/runner/releases/attempts/{id}/cancel")
  public Map<String, Object> cancel(
      @PathVariable UUID id,
      @RequestHeader(value = "X-Nexus-Runner", required = false) String token,
      @Valid @RequestBody Fence input) {
    auth.require(token);
    return service.transition(id, input.fence(), "CANCEL");
  }

  @PostMapping("/runner/releases/attempts/{id}/complete")
  public Map<String, Object> complete(
      @PathVariable UUID id,
      @RequestHeader(value = "X-Nexus-Runner", required = false) String token,
      @Valid @RequestBody ReleaseService.Observation input) {
    auth.require(token);
    return service.complete(id, input);
  }

  @PostMapping("/runner/releases/attempts/{id}/recover")
  public Map<String, Object> recover(
      @PathVariable UUID id,
      @RequestHeader(value = "X-Nexus-Runner", required = false) String token,
      @Valid @RequestBody ReleaseService.Observation input) {
    auth.require(token);
    return service.recover(id, input);
  }

  @PostMapping("/lines/{id}/deprecate")
  public Map<String, Object> deprecate(@PathVariable UUID id, @Valid @RequestBody Revision input) {
    return service.deprecate(id, input.expectedRevision());
  }

  @PostMapping("/runner/bindings/{id}/complete-migration")
  public Map<String, Object> migrate(
      @PathVariable UUID id,
      @RequestHeader(value = "X-Nexus-Runner", required = false) String token,
      @Valid @RequestBody Migration input) {
    auth.require(token);
    return service.migrate(
        id,
        input.targetBindingId(),
        input.expectedSourceRevision(),
        input.expectedTargetRevision());
  }
}
