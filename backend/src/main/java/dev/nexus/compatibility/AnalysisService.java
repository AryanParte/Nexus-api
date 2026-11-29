package dev.nexus.compatibility;

import dev.nexus.registry.RegistryFailure;
import dev.nexus.specification.OasdiffEngine;
import dev.nexus.specification.SpecProfile;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AnalysisService {
  private final JdbcTemplate db;
  private final io.micrometer.core.instrument.MeterRegistry meters;
  private final OasdiffEngine engine;
  private final Semaphore slots = new Semaphore(2);
  private final JsonMapper json = JsonMapper.builder().build();

  public AnalysisService(
      JdbcTemplate db,
      @Value("${NEXUS_OASDIFF_PATH:/usr/local/bin/oasdiff}") String executable,
      io.micrometer.core.instrument.MeterRegistry meters) {
    this.db = db;
    this.meters = meters;
    this.engine =
        new OasdiffEngine(
            Path.of(executable), Path.of(System.getProperty("java.io.tmpdir"), "nexus-comparison"));
  }

  private Map<String, Object> revision(UUID id) {
    var rows =
        db.queryForList(
            "SELECT s.*, l.api_id FROM spec_revision s JOIN api_line l ON l.id=s.line_id WHERE"
                + " s.id=?",
            id);
    if (rows.isEmpty())
      throw new RegistryFailure(404, "NOT_FOUND", "Specification revision does not exist.");
    return rows.getFirst();
  }

  public JsonNode analyze(UUID baselineId, UUID candidateId) {
    long start = System.nanoTime();
    String outcome = "ERROR";
    try {
      var result = performAnalysis(baselineId, candidateId);
      outcome =
          result.path("status").asText().equals("COMPLETE")
              ? result.path("structuralDecision").asText()
              : result.path("status").asText();
      return result;
    } catch (RegistryFailure failure) {
      outcome = "REJECTED";
      throw failure;
    } finally {
      meters
          .timer("nexus.analysis", "outcome", outcome)
          .record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
      org.slf4j.LoggerFactory.getLogger(getClass())
          .atInfo()
          .addKeyValue("outcome", outcome)
          .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000)
          .log("Compatibility analysis completed");
    }
  }

  private JsonNode performAnalysis(UUID baselineId, UUID candidateId) {
    if (!slots.tryAcquire())
      throw new RegistryFailure(503, "ANALYSIS_BUSY", "Analysis capacity is full. Retry later.");
    try {
      var baseline = revision(baselineId);
      var candidate = revision(candidateId);
      if (!baseline.get("api_id").equals(candidate.get("api_id")))
        throw new RegistryFailure(
            422, "DIFFERENT_APIS", "Compare revisions belonging to the same registered API.");
      // One query snapshots every protected baseline binding. No transaction spans the subprocess.
      Instant capturedAt = Instant.now();
      var bindings =
          db.queryForList(
              "SELECT b.id AS binding_id,b.consumer_id,c.name AS consumer_name,b.status,b.revision"
                  + " FROM consumer_binding b JOIN consumer c ON c.id=b.consumer_id WHERE"
                  + " b.line_id=? AND b.status IN ('ACTIVE','MIGRATING') ORDER BY b.id LIMIT 1001",
              baseline.get("line_id"));
      if (bindings.size() > 1000)
        throw new RegistryFailure(
            422, "IMPACT_LIMIT", "This MVP supports at most 1000 protected bindings per analysis.");
      byte[] oldBytes = (byte[]) baseline.get("content"),
          newBytes = (byte[]) candidate.get("content");
      long engineStart = System.nanoTime();
      var result = engine.analyze(oldBytes, newBytes);
      meters
          .timer(
              "nexus.compatibility",
              "status",
              result.status().name(),
              "decision",
              result.decision().name())
          .record(System.nanoTime() - engineStart, java.util.concurrent.TimeUnit.NANOSECONDS);
      var findings =
          result.findings().stream()
              .map(
                  f -> {
                    Map<String, Object> finding = new LinkedHashMap<>();
                    finding.put("ruleId", f.id());
                    finding.put("nativeLevel", f.level());
                    finding.put(
                        "severity",
                        switch (f.level()) {
                          case 1 -> "INFO";
                          case 2 -> "WARNING";
                          default -> "ERROR";
                        });
                    finding.put("blocking", f.level() >= 2);
                    finding.put("message", f.text());
                    finding.put("method", f.operation());
                    finding.put("path", f.path());
                    finding.put("guidance", MigrationAdvice.forRule(f.id()));
                    return finding;
                  })
              .toList();
      var impact = new ArrayList<Map<String, Object>>();
      for (var binding : bindings) {
        var item = new LinkedHashMap<>(binding);
        item.put(
            "assessment",
            result.status() != OasdiffEngine.Status.COMPLETE
                ? "NOT_ASSESSED"
                : findings.isEmpty() ? "NO_STRUCTURAL_FINDINGS" : "POTENTIALLY_AFFECTED");
        item.put("scope", "WHOLE_BASELINE_LINE");
        item.put("contractVerification", "NOT_VERIFIED");
        impact.add(item);
      }
      UUID id = UUID.randomUUID();
      Map<String, Object> report = new LinkedHashMap<>();
      report.put("id", id);
      report.put("baselineRevisionId", baselineId);
      report.put("candidateRevisionId", candidateId);
      report.put("baselineLineId", baseline.get("line_id"));
      report.put("candidateLineId", candidate.get("line_id"));
      report.put(
          "comparisonKind",
          baseline.get("line_id").equals(candidate.get("line_id"))
              ? "WITHIN_LINE"
              : "CROSS_LINE_MIGRATION");
      report.put("status", result.status());
      report.put("structuralDecision", result.decision());
      report.put("releaseAuthorized", false);
      // Never return process paths or arbitrary stderr as an infrastructure error explanation.
      report.put(
          "message",
          result.status() == OasdiffEngine.Status.ERROR
              ? "The compatibility engine could not complete. No compatibility conclusion is"
                    + " available."
              : result.message());
      report.put("baselineHash", SpecProfile.sha256(oldBytes));
      report.put("candidateHash", SpecProfile.sha256(newBytes));
      report.put("baselineAnalysisHash", result.baselineAnalysisHash());
      report.put("candidateAnalysisHash", result.candidateAnalysisHash());
      report.put("engineVersion", result.engineVersion());
      report.put("policyVersion", result.policyVersion());
      report.put("normalizationVersion", result.normalizationVersion());
      report.put("adviceVersion", MigrationAdvice.VERSION);
      report.put("elapsedMillis", result.elapsedMillis());
      report.put("completedAt", Instant.now().toString());
      report.put("consumerSnapshotAt", capturedAt.toString());
      report.put("consumers", impact);
      report.put("findings", findings);
      report.put("rawReportAvailable", result.rawChangelog() != null);
      String serialized = json.writeValueAsString(report);
      db.update(
          "INSERT INTO"
              + " compatibility_analysis(id,baseline_id,candidate_id,status,decision,report,raw_changelog)"
              + " VALUES (?,?,?,?,?,CAST(? AS jsonb),?)",
          id,
          baselineId,
          candidateId,
          result.status().name(),
          result.decision().name(),
          serialized,
          result.rawChangelog());
      return json.readTree(serialized);
    } finally {
      slots.release();
    }
  }

  public JsonNode get(UUID id) {
    var rows =
        db.queryForList("SELECT report::text AS report FROM compatibility_analysis WHERE id=?", id);
    if (rows.isEmpty()) throw new RegistryFailure(404, "NOT_FOUND", "Analysis does not exist.");
    return json.readTree((String) rows.getFirst().get("report"));
  }

  public String raw(UUID id) {
    get(id);
    String raw =
        db.queryForObject(
            "SELECT raw_changelog FROM compatibility_analysis WHERE id=?", String.class, id);
    if (raw == null)
      throw new RegistryFailure(
          409, "RAW_REPORT_UNAVAILABLE", "This analysis did not produce a complete native report.");
    return raw;
  }

  public List<Map<String, Object>> list(UUID baselineId, int limit, int offset) {
    if (limit < 1 || limit > 100 || offset < 0 || offset > 10000)
      throw new RegistryFailure(400, "INVALID_PAGE", "limit must be 1–100 and offset 0–10000.");
    revision(baselineId);
    return db.queryForList(
        "SELECT id,baseline_id,candidate_id,status,decision,created_at FROM compatibility_analysis"
            + " WHERE baseline_id=? ORDER BY created_at DESC,id LIMIT ? OFFSET ?",
        baselineId,
        limit,
        offset);
  }
}
