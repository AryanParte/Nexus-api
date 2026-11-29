package dev.nexus.specification;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Local-only, bounded adapter. An engine failure can never be interpreted as compatibility. */
public final class OasdiffEngine {
    public static final String ENGINE_VERSION = "1.41.0";
    public static final String POLICY_VERSION = "nexus-conservative-v1";
    public enum Status { COMPLETE, INVALID, UNSUPPORTED, ERROR }
    public enum Decision { ALLOW, BLOCK, ERROR }
    public record Finding(String id, int level, String text, String operation, String path) {}
    public record Report(Status status, Decision decision, List<Finding> findings, String message,
                         String baselineHash, String candidateHash, String baselineAnalysisHash, String candidateAnalysisHash,
                         String engineVersion, String policyVersion, String normalizationVersion, long elapsedMillis, String rawChangelog) {}

    private final Path executable;
    private final Path temporaryRoot;
    private final Duration timeout;
    private final int outputLimit;
    public OasdiffEngine(Path executable, Path temporaryRoot) { this(executable, temporaryRoot, Duration.ofSeconds(10), 2 * 1024 * 1024); }
    public OasdiffEngine(Path executable, Path temporaryRoot, Duration timeout, int outputLimit) {
        this.executable = executable.toAbsolutePath(); this.temporaryRoot = temporaryRoot;
        this.timeout = timeout; this.outputLimit = outputLimit;
    }

    public Report analyze(byte[] baseline, byte[] candidate) {
        long start = System.nanoTime(); Path directory = null;
        SpecProfile.Prepared base = null, revision = null;
        try {
            SpecProfile profile = new SpecProfile(); base = profile.prepare(baseline); revision = profile.prepare(candidate);
            Files.createDirectories(temporaryRoot);
            directory = Files.createTempDirectory(temporaryRoot, "nexus-analysis-");
            Files.write(directory.resolve("baseline.json"), base.normalized());
            Files.write(directory.resolve("candidate.json"), revision.normalized());
            Files.writeString(directory.resolve("engine-config.json"), "{}");
            ProcessOutput version = execute(directory, List.of("--version"));
            if (version.exitCode != 0 || !version.stdout.strip().equals("oasdiff version " + ENGINE_VERSION))
                throw new IOException("Unexpected oasdiff binary version");
            for (String name : List.of("baseline.json", "candidate.json")) {
                ProcessOutput validated = execute(directory, List.of("validate", name, "--format", "json", "--fail-on", "WARN", "--allow-external-refs=false", "--config", "engine-config.json"));
                if (validated.exitCode == 1 || validated.exitCode == 102 || validated.exitCode == 123)
                    return report(Status.INVALID, Decision.ERROR, List.of(), "OpenAPI semantic validation rejected " + name + ": " + boundedMessage(validated), base, revision, start);
                if (validated.exitCode != 0) throw new IOException("Validation process failed: " + boundedMessage(validated));
                // Even successful validation must supply the documented array, never an empty/garbled payload.
                JsonNode validationFindings = jsonArray(validated.stdout);
                for (JsonNode finding : validationFindings) if (level(finding) >= 2)
                    throw new IOException("Validator returned blocking findings with a success exit");
            }
            ProcessOutput changes = execute(directory, List.of("changelog", "baseline.json", "candidate.json", "--format", "json", "--allow-external-refs=false", "--config", "engine-config.json"));
            if (changes.exitCode != 0) throw new IOException("Comparison process failed: " + boundedMessage(changes));
            List<Finding> findings = new ArrayList<>();
            for (JsonNode finding : jsonArray(changes.stdout)) {
                if (!finding.path("id").isTextual() || finding.path("id").asText().isBlank()
                        || !finding.path("text").isTextual() || finding.path("text").asText().isBlank()) throw new IOException("Finding missing id/text");
                findings.add(new Finding(finding.path("id").asText(), level(finding), finding.path("text").asText(), finding.path("operation").asText(), finding.path("path").asText()));
            }
            findings.sort(Comparator.comparing(Finding::id).thenComparing(Finding::path).thenComparing(Finding::operation).thenComparing(Finding::text));
            Decision decision = findings.stream().anyMatch(f -> f.level >= 2) ? Decision.BLOCK : Decision.ALLOW;
            return report(Status.COMPLETE, decision, List.copyOf(findings), "Analysis completed", base, revision, start, changes.stdout);
        } catch (SpecProfile.Rejected rejected) {
            return report(rejected.unsupported() ? Status.UNSUPPORTED : Status.INVALID, Decision.ERROR, List.of(), rejected.getMessage(), base, revision, start);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return report(Status.ERROR, Decision.ERROR, List.of(), "Analysis interrupted", base, revision, start);
        } catch (Exception failure) {
            return report(Status.ERROR, Decision.ERROR, List.of(), failure.getMessage(), base, revision, start);
        } finally {
            if (directory != null) try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            } catch (IOException cleanupFailure) { throw new IllegalStateException("Failed to clean analysis directory", cleanupFailure); }
        }
    }
    private static Report report(Status status, Decision decision, List<Finding> findings, String message, SpecProfile.Prepared base, SpecProfile.Prepared revision, long start) {
        return report(status, decision, findings, message, base, revision, start, null);
    }
    private static Report report(Status status, Decision decision, List<Finding> findings, String message, SpecProfile.Prepared base, SpecProfile.Prepared revision, long start, String raw) {
        return new Report(status, decision, findings, message, base == null ? "" : base.originalHash(), revision == null ? "" : revision.originalHash(),
                base == null ? "" : base.normalizedHash(), revision == null ? "" : revision.normalizedHash(), ENGINE_VERSION, POLICY_VERSION, SpecProfile.VERSION,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), raw);
    }
    private static JsonNode jsonArray(String value) throws IOException {
        JsonNode parsed = SpecProfile.JSON.readTree(value);
        if (parsed == null || !parsed.isArray()) throw new IOException("Engine output is not a JSON array");
        return parsed;
    }
    private static int level(JsonNode finding) throws IOException {
        JsonNode level = finding.path("level");
        if (!level.isIntegralNumber() || !level.canConvertToInt() || level.intValue() < 1 || level.intValue() > 3) throw new IOException("Unknown engine severity");
        return level.intValue();
    }
    private record ProcessOutput(int exitCode, String stdout, String stderr) {}
    private ProcessOutput execute(Path directory, List<String> arguments) throws Exception {
        List<String> command = new ArrayList<>(); command.add(executable.toString()); command.addAll(arguments);
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile());
        builder.environment().keySet().removeIf(key -> key.startsWith("OASDIFF_"));
        builder.environment().put("NO_COLOR", "1");
        Process process = builder.start(); process.getOutputStream().close();
        var executor = Executors.newFixedThreadPool(2);
        Future<String> stdout = executor.submit(() -> readBounded(process.getInputStream()));
        Future<String> stderr = executor.submit(() -> readBounded(process.getErrorStream()));
        long deadline = System.nanoTime() + timeout.toNanos();
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) throw new IOException("Engine timed out");
            long remaining = Math.max(1, deadline - System.nanoTime());
            String out = stdout.get(remaining, TimeUnit.NANOSECONDS);
            remaining = Math.max(1, deadline - System.nanoTime());
            String err = stderr.get(remaining, TimeUnit.NANOSECONDS);
            return new ProcessOutput(process.exitValue(), out, err);
        } finally {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            if (process.isAlive()) process.destroyForcibly();
            process.getInputStream().close(); process.getErrorStream().close();
            stdout.cancel(true); stderr.cancel(true); executor.shutdownNow();
        }
    }
    private String readBounded(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[8192];
        for (int read; (read = stream.read(buffer)) != -1;) {
            if (out.size() + read > outputLimit) throw new IOException("Engine output limit exceeded");
            out.write(buffer, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8);
    }
    private static String boundedMessage(ProcessOutput output) {
        String message = "exit=" + output.exitCode + " " + output.stderr + " " + output.stdout;
        return message.substring(0, Math.min(1000, message.length()));
    }
}
