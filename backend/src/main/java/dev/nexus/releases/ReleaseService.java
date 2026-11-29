package dev.nexus.releases;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.nexus.contracts.ContractController.VerificationInput;
import dev.nexus.contracts.ContractService;
import dev.nexus.registry.RegistryFailure;
import dev.nexus.specification.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ReleaseService {
  public static final String POLICY = "nexus-release-v1";
  private final JdbcTemplate db;
  private final io.micrometer.core.instrument.MeterRegistry meters;
  private final TransactionTemplate tx;
  private final ContractService contracts;

  public ReleaseService(
      JdbcTemplate db,
      org.springframework.transaction.PlatformTransactionManager manager,
      ContractService contracts,
      io.micrometer.core.instrument.MeterRegistry meters) {
    this.db = db;
    this.meters = meters;
    this.tx = new TransactionTemplate(manager);
    this.contracts = contracts;
  }

  public record Surface(
      @NotNull UUID lineId,
      @NotNull UUID revisionId,
      @NotNull @Size(max = 100) List<@NotNull UUID> analysisIds,
      @NotNull @Size(max = 100) List<@NotNull UUID> verificationIds) {}

  public record Candidate(
      @NotNull UUID id,
      @NotNull @Pattern(regexp = "RELEASE|RESTORE") String action,
      @NotNull @Pattern(regexp = "sha256:[a-f0-9]{64}") String providerImageId,
      @NotNull @Pattern(regexp = "[a-f0-9]{64}") String configurationHash,
      @NotNull @Size(max = 20) List<@NotNull @Valid Surface> surfaces,
      @NotNull @Size(max = 20) List<@NotNull UUID> retireLineIds) {}

  public record Observation(
      @Positive long fence,
      @NotNull @Size(max = 71) String providerImageId,
      @NotNull @Size(max = 64) String configurationHash,
      @NotNull @Size(max = 20) Map<@NotNull UUID, @NotNull UUID> manifest,
      boolean healthy,
      boolean absent) {}

  private RegistryFailure error(String code, String message) {
    return new RegistryFailure(409, code, message);
  }

  private Map<String, Object> one(String sql, Object... args) {
    var rows = db.queryForList(sql, args);
    if (rows.isEmpty())
      throw new RegistryFailure(404, "NOT_FOUND", "Release resource does not exist.");
    return rows.getFirst();
  }

  private JsonNode parse(String text) {
    try {
      return SpecProfile.JSON.readTree(text);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private String json(Object value) {
    try {
      return SpecProfile.JSON.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private JsonNode canonical(JsonNode n) {
    if (n.isObject()) {
      ObjectNode o = SpecProfile.JSON.createObjectNode();
      var keys = new TreeSet<String>();
      n.fieldNames().forEachRemaining(keys::add);
      for (String k : keys) o.set(k, canonical(n.get(k)));
      return o;
    }
    if (n.isArray()) {
      var a = SpecProfile.JSON.createArrayNode();
      n.forEach(v -> a.add(canonical(v)));
      return a;
    }
    return n;
  }

  private String hash(Object value) {
    return SpecProfile.sha256(
        json(canonical(SpecProfile.JSON.valueToTree(value))).getBytes(StandardCharsets.UTF_8));
  }

  private Map<String, Object> lock() {
    return one("SELECT * FROM deployment_slot WHERE singleton FOR UPDATE");
  }

  private long epoch(Map<String, Object> slot) {
    return ((Number) slot.get("registry_epoch")).longValue();
  }

  private void internal() {
    db.execute("SET LOCAL nexus.release_internal='true'");
  }

  private Map<UUID, UUID> manifest(List<Surface> surfaces) {
    var result = new TreeMap<UUID, UUID>();
    for (var s : surfaces) {
      if (result.put(s.lineId(), s.revisionId()) != null)
        throw error("DUPLICATE_LINE", "Manifest contains a repeated line.");
    }
    return result;
  }

  private void checkManifest(Map<UUID, UUID> manifest) {
    for (var e : manifest.entrySet())
      if (!one("SELECT line_id FROM spec_revision WHERE id=?", e.getValue())
          .get("line_id")
          .equals(e.getKey()))
        throw error("WRONG_LINE", "Revision does not belong to manifest line.");
  }

  public Map<String, Object> trust(VerificationInput input, Map<UUID, UUID> manifest) {
    return tx.execute(
        t -> {
          var slot = lock();
          checkManifest(manifest);
          if (!manifest.containsKey(input.lineId()))
            throw error("MISSING_SURFACE", "Verified line is absent from the manifest.");
          var result =
              contracts.verify(
                  input.lineId(),
                  input.contractIds(),
                  input.providerImageId(),
                  input.configurationHash(),
                  input.evidence());
          db.update(
              "INSERT INTO runner_verification(verification_id,manifest_hash,registry_epoch) VALUES"
                  + " (?,?,?)",
              result.get("id"),
              hash(manifest),
              epoch(slot));
          return result;
        });
  }

  public Map<String, Object> select(UUID bindingId, UUID contractId, long revision) {
    return tx.execute(
        t -> {
          lock();
          var b = one("SELECT * FROM consumer_binding WHERE id=?", bindingId);
          if (((Number) b.get("revision")).longValue() != revision)
            throw error("STALE_REVISION", "Binding changed.");
          if (b.get("required_contract_id") != null) {
            if (b.get("required_contract_id").equals(contractId)) return b;
            throw error(
                "PROTECTED_CONTRACT",
                "An established expectation cannot be replaced in place; complete a verified"
                    + " migration.");
          }
          if (!one("SELECT binding_id FROM consumer_contract WHERE id=?", contractId)
              .get("binding_id")
              .equals(bindingId))
            throw error("WRONG_BINDING", "Contract belongs to another binding.");
          db.update(
              "UPDATE consumer_binding SET required_contract_id=?,revision=revision+1 WHERE id=?",
              contractId,
              bindingId);
          return one("SELECT * FROM consumer_binding WHERE id=?", bindingId);
        });
  }

  public JsonNode decide(Candidate input) {
    long start = System.nanoTime();
    String outcome = "ERROR";
    try {
      var result = evaluate(input);
      outcome = result.path("decision").asText();
      return result;
    } finally {
      meters
          .timer("nexus.release.evaluation", "outcome", outcome)
          .record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
      org.slf4j.LoggerFactory.getLogger(getClass())
          .atInfo()
          .addKeyValue("outcome", outcome)
          .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000)
          .log("Release evaluation completed");
    }
  }

  private JsonNode evaluate(Candidate input) {
    return tx.execute(
        t -> {
          var slot = lock();
          String requestHash = hash(input);
          var previous = db.queryForList("SELECT * FROM release_decision WHERE id=?", input.id());
          if (!previous.isEmpty()) {
            if (!previous.getFirst().get("request_hash").equals(requestHash))
              throw error("IDEMPOTENCY_CONFLICT", "Decision ID was used with different inputs.");
            return parse((String) previous.getFirst().get("report").toString());
          }
          var manifest = manifest(input.surfaces());
          checkManifest(manifest);
          String manifestHash = hash(manifest);
          var reasons = new ArrayList<Map<String, String>>();
          var required = new ArrayList<Map<String, Object>>();
          java.util.function.BiConsumer<String, String> block =
              (code, detail) -> reasons.add(Map.of("code", code, "detail", detail));
          if (manifest.isEmpty() && input.retireLineIds().isEmpty())
            block.accept("EMPTY_MANIFEST", "An empty no-op artifact cannot be released.");
          var retired = new HashSet<>(input.retireLineIds());
          if (retired.size() != input.retireLineIds().size())
            block.accept("DUPLICATE_RETIREMENT", "Retirement selection contains duplicates.");
          var live =
              db.queryForList(
                  "SELECT id,status FROM api_line WHERE status IN ('ACTIVE','DEPRECATED') ORDER BY"
                      + " id");
          for (var line : live) {
            UUID id = (UUID) line.get("id");
            if (!manifest.containsKey(id) && !retired.contains(id))
              block.accept("OMITTED_SUPPORTED_LINE", id.toString());
          }
          for (UUID id : retired) {
            var line = one("SELECT status FROM api_line WHERE id=?", id);
            if (manifest.containsKey(id)
                || !Set.of("ACTIVE", "DEPRECATED").contains(line.get("status")))
              block.accept("INVALID_RETIREMENT", id.toString());
            if (db.queryForObject(
                    "SELECT count(*) FROM consumer_binding WHERE line_id=? AND status IN"
                        + " ('ACTIVE','MIGRATING')",
                    Integer.class,
                    id)
                > 0) block.accept("PROTECTED_CONSUMERS", id.toString());
          }
          for (var surface : input.surfaces()) {
            var line = one("SELECT status FROM api_line WHERE id=?", surface.lineId());
            if (line.get("status").equals("RETIRED"))
              block.accept("RETIRED_LINE", surface.lineId().toString());
            var baselines =
                db.queryForList(
                    "SELECT revision_id FROM published_revision WHERE line_id=? ORDER BY"
                        + " revision_id LIMIT 101",
                    surface.lineId());
            if (baselines.size() > 100) {
              block.accept("BASELINE_LIMIT", surface.lineId().toString());
              continue;
            }
            if (baselines.isEmpty())
              baselines = List.of(Map.of("revision_id", surface.revisionId()));
            Map<UUID, JsonNode> analyses = new HashMap<>();
            for (UUID aid : surface.analysisIds())
              analyses.put(
                  aid,
                  parse(
                      (String)
                          one(
                                  "SELECT (report - 'findings' - 'consumers')::text AS report FROM"
                                      + " compatibility_analysis WHERE id=?",
                                  aid)
                              .get("report")));
            Set<String> expectedBaselines = new HashSet<>();
            for (var b : baselines) expectedBaselines.add(b.get("revision_id").toString());
            Set<String> suppliedBaselines = new HashSet<>();
            for (UUID aid : surface.analysisIds()) {
              var a = analyses.get(aid);
              if (!expectedBaselines.contains(a.path("baselineRevisionId").asText())
                  || !suppliedBaselines.add(a.path("baselineRevisionId").asText())
                  || !a.path("candidateRevisionId").asText().equals(surface.revisionId().toString())
                  || !a.path("status").asText().equals("COMPLETE")
                  || !a.path("structuralDecision").asText().equals("ALLOW"))
                block.accept("INVALID_STRUCTURAL_SELECTION", aid.toString());
            }
            for (var baseline : baselines) {
              UUID id = (UUID) baseline.get("revision_id");
              boolean found = false;
              for (UUID analysisId : surface.analysisIds()) {
                var a = analyses.get(analysisId);
                if (a.path("baselineRevisionId").asText().equals(id.toString())
                    && a.path("candidateRevisionId")
                        .asText()
                        .equals(surface.revisionId().toString())
                    && a.path("status").asText().equals("COMPLETE")
                    && a.path("structuralDecision").asText().equals("ALLOW")
                    && a.path("engineVersion").asText().equals(OasdiffEngine.ENGINE_VERSION)
                    && a.path("policyVersion").asText().equals(OasdiffEngine.POLICY_VERSION)
                    && a.path("normalizationVersion").asText().equals(SpecProfile.VERSION))
                  found = true;
              }
              if (!found)
                block.accept("STRUCTURAL_EVIDENCE_REQUIRED", id + " -> " + surface.revisionId());
              required.add(
                  Map.of(
                      "baselineId",
                      id,
                      "baselineHash",
                      one("SELECT sha256 FROM spec_revision WHERE id=?", id).get("sha256"),
                      "candidateId",
                      surface.revisionId(),
                      "candidateHash",
                      one("SELECT sha256 FROM spec_revision WHERE id=?", surface.revisionId())
                          .get("sha256")));
            }
            var bindings =
                db.queryForList(
                    "SELECT * FROM consumer_binding WHERE line_id=? AND status IN"
                        + " ('ACTIVE','MIGRATING') ORDER BY id LIMIT 101",
                    surface.lineId());
            if (bindings.size() > 100) {
              block.accept("BINDING_LIMIT", surface.lineId().toString());
              continue;
            }
            if (bindings.isEmpty() && line.get("status").equals("DRAFT"))
              block.accept("NEW_LINE_REQUIRES_CONSUMER", surface.lineId().toString());
            var contractIds = new HashSet<String>();
            boolean selectionValid = true;
            for (var b : bindings) {
              if (b.get("required_contract_id") == null) {
                block.accept("CONTRACT_NOT_SELECTED", b.get("id").toString());
                selectionValid = false;
              } else contractIds.add(b.get("required_contract_id").toString());
            }
            if ((!bindings.isEmpty() && surface.verificationIds().size() != 1)
                || (bindings.isEmpty() && !surface.verificationIds().isEmpty()))
              block.accept("INVALID_VERIFICATION_SELECTION", surface.lineId().toString());
            if (!contractIds.isEmpty() && selectionValid) {
              boolean verified = false;
              for (UUID verificationId : surface.verificationIds()) {
                var rows =
                    db.queryForList(
                        "SELECT v.report::text AS report,r.manifest_hash,r.registry_epoch FROM"
                            + " contract_verification v JOIN runner_verification r ON"
                            + " r.verification_id=v.id WHERE v.id=?",
                        verificationId);
                if (rows.isEmpty()) continue;
                var row = rows.getFirst();
                var v = parse((String) row.get("report"));
                if (!v.path("lineId").asText().equals(surface.lineId().toString())
                    || !v.path("status").asText().equals("PASS")
                    || !v.path("providerImageId").asText().equals(input.providerImageId())
                    || !v.path("configurationHash").asText().equals(input.configurationHash())
                    || !manifestHash.equals(row.get("manifest_hash"))
                    || ((Number) row.get("registry_epoch")).longValue() != epoch(slot)) continue;
                var actual = new HashSet<String>();
                boolean fresh = true;
                for (var c : v.path("selectedContracts")) {
                  actual.add(c.path("contractId").asText());
                  var b =
                      bindings.stream()
                          .filter(x -> x.get("id").toString().equals(c.path("bindingId").asText()))
                          .findFirst();
                  if (b.isEmpty()
                      || ((Number) b.get().get("revision")).longValue()
                          != c.path("bindingRevision").asLong()
                      || !b.get().get("status").equals(c.path("bindingStatus").asText()))
                    fresh = false;
                }
                if (fresh
                    && actual.equals(contractIds)
                    && v.path("nativeEvidence").path("pactVersion").asText().equals("4.6.15"))
                  verified = true;
              }
              if (!verified)
                block.accept("TRUSTED_CONTRACT_EVIDENCE_REQUIRED", surface.lineId().toString());
            }
            required.add(
                Map.of(
                    "lineId",
                    surface.lineId(),
                    "lineAction",
                    line.get("status").equals("DRAFT") ? "NEW_LINE" : "REPLACE",
                    "protectedBindings",
                    bindings.stream()
                        .map(
                            b -> {
                              var copy = new LinkedHashMap<>(b);
                              copy.remove("created_at");
                              if (b.get("required_contract_id") != null)
                                copy.put(
                                    "requiredContract",
                                    one(
                                        "SELECT id,sha256,consumer_build FROM consumer_contract"
                                            + " WHERE id=?",
                                        b.get("required_contract_id")));
                              return copy;
                            })
                        .toList()));
          }
          if (input.action().equals("RESTORE")) {
            boolean known = false;
            for (var row :
                db.queryForList(
                    "SELECT d.report::text AS report FROM release_attempt a JOIN release_decision d"
                        + " ON d.id=a.decision_id WHERE a.state='SUCCEEDED'")) {
              var prior = parse((String) row.get("report"));
              if (prior.path("providerImageId").asText().equals(input.providerImageId())
                  && prior.path("configurationHash").asText().equals(input.configurationHash())
                  && prior.path("manifestHash").asText().equals(manifestHash)) known = true;
            }
            if (!known)
              block.accept(
                  "UNKNOWN_RESTORE_ARTIFACT",
                  "Restore requires a previously successful exact artifact and manifest.");
          }
          Map<String, Object> report = new LinkedHashMap<>();
          report.put("id", input.id());
          report.put("action", input.action());
          report.put("decision", reasons.isEmpty() ? "ALLOW" : "BLOCK");
          report.put("policyVersion", POLICY);
          report.put("engineVersion", OasdiffEngine.ENGINE_VERSION);
          report.put("structuralPolicyVersion", OasdiffEngine.POLICY_VERSION);
          report.put("normalizationVersion", SpecProfile.VERSION);
          report.put("verifierVersion", "4.6.15");
          report.put("registryEpoch", epoch(slot));
          report.put("providerImageId", input.providerImageId());
          report.put("configurationHash", input.configurationHash());
          report.put("manifest", manifest);
          report.put("manifestHash", manifestHash);
          report.put("retireLineIds", input.retireLineIds());
          report.put("requiredChecks", required);
          report.put("reasons", reasons);
          report.put("request", input);
          report.put("activationCompleted", false);
          String serialized = json(report);
          db.update(
              "INSERT INTO release_decision(id,request_hash,registry_epoch,decision,report) VALUES"
                  + " (?,?,?,?,CAST(? AS jsonb))",
              input.id(),
              requestHash,
              epoch(slot),
              report.get("decision"),
              serialized);
          return parse(serialized);
        });
  }

  public List<Map<String, Object>> history(boolean attempts, int limit, int offset) {
    if (limit < 1 || limit > 100 || offset < 0 || offset > 10000)
      throw new RegistryFailure(400, "INVALID_PAGE", "limit must be 1–100 and offset 0–10000.");
    String query =
        attempts
            ? "SELECT * FROM release_attempt ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?"
            : "SELECT id,decision,registry_epoch,created_at,report->>'action' AS"
                + " action,report->>'providerImageId' AS provider_image_id FROM release_decision"
                + " ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?";
    return db.queryForList(query, limit, offset);
  }

  public String decision(UUID id) {
    return (String)
        one("SELECT report::text AS report FROM release_decision WHERE id=?", id).get("report");
  }

  public Map<String, Object> attempt(UUID id) {
    return one("SELECT * FROM release_attempt WHERE id=?", id);
  }

  public List<Map<String, Object>> events(UUID id) {
    attempt(id);
    return db.queryForList(
        "SELECT action,created_at FROM release_event WHERE attempt_id=? ORDER BY sequence", id);
  }

  public Map<String, Object> deployment() {
    return one("SELECT * FROM deployment_slot WHERE singleton");
  }

  private void event(UUID id, String action, Object payload) {
    db.update(
        "INSERT INTO release_event(attempt_id,action,payload_hash) VALUES (?,?,?)",
        id,
        action,
        hash(payload));
  }

  private boolean repeated(UUID id, String action, Object payload) {
    var rows =
        db.queryForList(
            "SELECT payload_hash FROM release_event WHERE attempt_id=? AND action=?", id, action);
    if (rows.isEmpty()) return false;
    if (!rows.getFirst().get("payload_hash").equals(hash(payload)))
      throw error("IDEMPOTENCY_CONFLICT", "Transition retry has different inputs.");
    return true;
  }

  public Map<String, Object> claim(UUID id, UUID decisionId) {
    return tx.execute(
        t -> {
          var slot = lock();
          var existing = db.queryForList("SELECT * FROM release_attempt WHERE id=?", id);
          if (!existing.isEmpty()) {
            if (!existing.getFirst().get("decision_id").equals(decisionId))
              throw error("IDEMPOTENCY_CONFLICT", "Attempt ID already used.");
            return existing.getFirst();
          }
          var d = parse(decision(decisionId));
          if (!d.path("decision").asText().equals("ALLOW"))
            throw error("RELEASE_BLOCKED", "Decision blocks release.");
          if (d.path("registryEpoch").asLong() != epoch(slot)
              || !d.path("policyVersion").asText().equals(POLICY)
              || !d.path("engineVersion").asText().equals(OasdiffEngine.ENGINE_VERSION)
              || !d.path("structuralPolicyVersion").asText().equals(OasdiffEngine.POLICY_VERSION)
              || !d.path("normalizationVersion").asText().equals(SpecProfile.VERSION)
              || !d.path("verifierVersion").asText().equals("4.6.15"))
            throw error(
                "STALE_DECISION", "Registry or policy changed; obtain new evidence and decision.");
          if (slot.get("reserved_attempt") != null)
            throw error(
                "DEPLOYMENT_RESERVED", "An attempt requires completion or explicit recovery.");
          long fence = ((Number) slot.get("fence")).longValue() + 1;
          db.update(
              "INSERT INTO release_attempt(id,decision_id,fence,state) VALUES (?,?,?,'RESERVED')",
              id,
              decisionId,
              fence);
          db.update(
              "UPDATE deployment_slot SET reserved_attempt=?,fence=? WHERE singleton", id, fence);
          event(id, "RESERVED", decisionId);
          return attempt(id);
        });
  }

  private Map<String, Object> owned(UUID id, long fence, Map<String, Object> slot) {
    var a = attempt(id);
    if (!id.equals(slot.get("reserved_attempt")) || ((Number) a.get("fence")).longValue() != fence)
      throw error("STALE_FENCE", "Attempt does not own the reservation.");
    return a;
  }

  public Map<String, Object> transition(UUID id, long fence, String action) {
    return tx.execute(
        t -> {
          var slot = lock();
          if (repeated(id, action, fence)) return attempt(id);
          var a = owned(id, fence, slot);
          if (!a.get("state").equals("RESERVED"))
            throw error("INVALID_STATE", "Transition requires RESERVED state.");
          String state = action.equals("BEGIN") ? "ACTIVATING" : "CANCELLED";
          db.update("UPDATE release_attempt SET state=? WHERE id=?", state, id);
          if (state.equals("CANCELLED"))
            db.update("UPDATE deployment_slot SET reserved_attempt=NULL WHERE singleton");
          event(id, action, fence);
          return attempt(id);
        });
  }

  private boolean matches(JsonNode decision, Observation observed) {
    return observed.healthy()
        && !observed.absent()
        && decision.path("providerImageId").asText().equals(observed.providerImageId())
        && decision.path("configurationHash").asText().equals(observed.configurationHash())
        && decision.path("manifestHash").asText().equals(hash(observed.manifest()));
  }

  public Map<String, Object> complete(UUID id, Observation observation) {
    return tx.execute(
        t -> {
          var slot = lock();
          if (repeated(id, "COMPLETE", observation)) return attempt(id);
          var a = owned(id, observation.fence(), slot);
          if (!a.get("state").equals("ACTIVATING"))
            throw error("INVALID_STATE", "Completion requires ACTIVATING state.");
          var d = parse(decision((UUID) a.get("decision_id")));
          if (!matches(d, observation) || d.path("registryEpoch").asLong() != epoch(slot)) {
            db.update("UPDATE release_attempt SET state='RECOVERY_REQUIRED' WHERE id=?", id);
          } else {
            internal();
            for (var field : d.path("manifest").properties()) {
              UUID line = UUID.fromString(field.getKey()),
                  revision = UUID.fromString(field.getValue().asText());
              db.update(
                  "INSERT INTO published_revision(line_id,revision_id,attempt_id) VALUES (?,?,?) ON"
                      + " CONFLICT DO NOTHING",
                  line,
                  revision,
                  id);
              db.update(
                  "UPDATE api_line SET status=CASE WHEN status='DEPRECATED' THEN status ELSE"
                      + " 'ACTIVE' END,revision=revision+1 WHERE id=?",
                  line);
            }
            for (var line : d.path("retireLineIds"))
              db.update(
                  "UPDATE api_line SET status='RETIRED',revision=revision+1 WHERE id=?",
                  UUID.fromString(line.asText()));
            db.update("UPDATE release_attempt SET state='SUCCEEDED' WHERE id=?", id);
            db.update(
                "UPDATE deployment_slot SET active_attempt=?,reserved_attempt=NULL WHERE singleton",
                id);
          }
          event(id, "COMPLETE", observation);
          return attempt(id);
        });
  }

  public Map<String, Object> recover(UUID id, Observation observation) {
    return tx.execute(
        t -> {
          var slot = lock();
          if (repeated(id, "RECOVER", observation)) return attempt(id);
          var a = owned(id, observation.fence(), slot);
          if (!Set.of("ACTIVATING", "RECOVERY_REQUIRED").contains(a.get("state")))
            throw error("INVALID_STATE", "Recovery requires uncertain activation.");
          boolean restored;
          if (slot.get("active_attempt") == null)
            restored =
                observation.absent()
                    && observation.manifest().isEmpty()
                    && observation.providerImageId().isEmpty()
                    && observation.configurationHash().isEmpty();
          else {
            var active = attempt((UUID) slot.get("active_attempt"));
            restored = matches(parse(decision((UUID) active.get("decision_id"))), observation);
          }
          if (!restored)
            throw error(
                "RECOVERY_MISMATCH", "Previous deployment has not been confirmed restored.");
          db.update("UPDATE release_attempt SET state='RECOVERED' WHERE id=?", id);
          db.update("UPDATE deployment_slot SET reserved_attempt=NULL WHERE singleton");
          event(id, "RECOVER", observation);
          return attempt(id);
        });
  }

  public Map<String, Object> deprecate(UUID line, long revision) {
    return tx.execute(
        t -> {
          lock();
          int changed =
              db.update(
                  "UPDATE api_line SET status='DEPRECATED',revision=revision+1 WHERE id=? AND"
                      + " revision=? AND status='ACTIVE'",
                  line,
                  revision);
          if (changed != 1)
            throw error("STALE_REVISION", "An active line with the expected revision is required.");
          return one("SELECT * FROM api_line WHERE id=?", line);
        });
  }

  public Map<String, Object> migrate(
      UUID oldBinding, UUID newBinding, long oldRevision, long newRevision) {
    return tx.execute(
        t -> {
          var slot = lock();
          var old = one("SELECT * FROM consumer_binding WHERE id=?", oldBinding);
          var next = one("SELECT * FROM consumer_binding WHERE id=?", newBinding);
          if (!old.get("status").equals("MIGRATING")
              || !next.get("status").equals("ACTIVE")
              || !old.get("consumer_id").equals(next.get("consumer_id"))
              || old.get("line_id").equals(next.get("line_id"))
              || ((Number) old.get("revision")).longValue() != oldRevision
              || ((Number) next.get("revision")).longValue() != newRevision
              || next.get("required_contract_id") == null)
            throw error(
                "INVALID_MIGRATION",
                "Expected migrating source and verified active target for the same consumer.");
          if (!one("SELECT api_id FROM api_line WHERE id=?", old.get("line_id"))
              .get("api_id")
              .equals(
                  one("SELECT api_id FROM api_line WHERE id=?", next.get("line_id")).get("api_id")))
            throw error("INVALID_MIGRATION", "Migration must remain within the same API.");
          if (slot.get("active_attempt") == null)
            throw error("NO_ACTIVE_DEPLOYMENT", "No confirmed active deployment.");
          var active = attempt((UUID) slot.get("active_attempt"));
          var d = parse(decision((UUID) active.get("decision_id")));
          boolean verified = false;
          for (var surface : d.path("request").path("surfaces")) {
            if (!surface.path("lineId").asText().equals(next.get("line_id").toString())) continue;
            for (var evidence : surface.path("verificationIds")) {
              var v = parse(contracts.verification(UUID.fromString(evidence.asText())));
              if (!v.path("status").asText().equals("PASS")) continue;
              for (var c : v.path("selectedContracts"))
                if (c.path("contractId")
                        .asText()
                        .equals(next.get("required_contract_id").toString())
                    && c.path("bindingRevision").asLong() == newRevision) verified = true;
            }
          }
          if (!verified)
            throw error(
                "MIGRATION_NOT_VERIFIED",
                "Active deployment lacks the target contract/build evidence.");
          db.update(
              "UPDATE consumer_binding SET status='RETIRED',revision=revision+1 WHERE id=?",
              oldBinding);
          return one("SELECT * FROM consumer_binding WHERE id=?", oldBinding);
        });
  }
}
