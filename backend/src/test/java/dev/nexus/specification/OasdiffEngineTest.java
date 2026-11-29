package dev.nexus.specification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static dev.nexus.specification.OasdiffEngine.Decision.*;
import static dev.nexus.specification.OasdiffEngine.Status.COMPLETE;
import static dev.nexus.specification.OasdiffEngine.Status.INVALID;
import static dev.nexus.specification.OasdiffEngine.Status.UNSUPPORTED;
import static org.junit.jupiter.api.Assertions.*;

class OasdiffEngineTest {
    @TempDir Path temporary;
    static final List<Object> EVIDENCE = new ArrayList<>();
    static final byte[] BASELINE;
    static {
        try { BASELINE = OasdiffEngineTest.class.getResourceAsStream("/fixtures/orders-v1.yaml").readAllBytes(); }
        catch (Exception exception) { throw new ExceptionInInitializerError(exception); }
    }
    OasdiffEngine real() {
        String binary = System.getProperty("oasdiff.binary", Path.of("../work/toolchains/oasdiff/oasdiff").toAbsolutePath().toString());
        assertNotNull(binary, "Set OASDIFF_BIN or -Doasdiff.binary; real engine tests must not silently skip");
        assertTrue(Files.isExecutable(Path.of(binary)), "Executable oasdiff required");
        return new OasdiffEngine(Path.of(binary), temporary.resolve("runs"));
    }
    static ObjectNode document() throws Exception {
        return (ObjectNode) SpecProfile.JSON.readTree(new SpecProfile().prepare(BASELINE).normalized());
    }
    static ObjectNode object(JsonNode node, String pointer) { return (ObjectNode) node.at(pointer); }
    static ArrayNode array(JsonNode node, String pointer) { return (ArrayNode) node.at(pointer); }
    static byte[] bytes(JsonNode node) throws Exception { return SpecProfile.JSON.writeValueAsBytes(node); }
    OasdiffEngine.Report check(String name, byte[] base, byte[] candidate, OasdiffEngine.Decision decision, String rule) throws Exception {
        var result = real().analyze(base, candidate);
        record(name, result);
        assertEquals(COMPLETE, result.status(), () -> name + ": " + result.message());
        assertEquals(decision, result.decision(), () -> name + ": " + result.findings());
        if (rule != null) assertTrue(result.findings().stream().anyMatch(f -> f.id().equals(rule)), () -> "Missing " + rule + ": " + result.findings());
        assertCleanup();
        return result;
    }
    void mutate(String name, Consumer<ObjectNode> mutation, OasdiffEngine.Decision decision, String rule) throws Exception {
        ObjectNode next = document(); mutation.accept(next); check(name, BASELINE, bytes(next), decision, rule);
    }
    static synchronized void record(String name, OasdiffEngine.Report report) {
        var entry = new LinkedHashMap<String, Object>(); entry.put("case", name); entry.put("report", report); EVIDENCE.add(entry);
    }
    void assertCleanup() throws Exception {
        if (Files.exists(temporary.resolve("runs"))) try (var paths = Files.list(temporary.resolve("runs"))) { assertEquals(0, paths.count()); }
    }
    @AfterAll static void evidence() throws Exception {
        Files.createDirectories(Path.of("target"));
        SpecProfile.JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("target/compatibility-evidence.json").toFile(), EVIDENCE);
    }

    @Test void identicalDocuments() throws Exception { check("identical", BASELINE, BASELINE, ALLOW, null); }
    @Test void jsonAndYamlAreEquivalent() throws Exception { check("yaml-json-equivalence", BASELINE, bytes(document()), ALLOW, null); }
    @Test void openApi303IsSupported() throws Exception {
        ObjectNode n = document(); n.put("openapi", "3.0.3");
        check("openapi-303-identical", bytes(n), bytes(n), ALLOW, null);
    }
    @Test void addedEndpoint() throws Exception {
        mutate("added-endpoint", n -> object(n, "/paths").set("/health", SpecProfile.JSON.createObjectNode().set("get", SpecProfile.JSON.createObjectNode().put("operationId", "health").set("responses", SpecProfile.JSON.createObjectNode().set("200", SpecProfile.JSON.createObjectNode().put("description", "ok"))))), ALLOW, "endpoint-added");
    }
    @Test void addedOptionalRequestParameter() throws Exception {
        mutate("optional-query-added", n -> array(n, "/paths/~1orders~1{id}/get/parameters").add(SpecProfile.JSON.createObjectNode().put("name", "expand").put("in", "query").set("schema", SpecProfile.JSON.createObjectNode().put("type", "string"))), ALLOW, null);
    }
    @Test void operationRemoved() throws Exception { mutate("operation-removed", n -> object(n, "/paths").remove("/orders/{id}"), BLOCK, "api-path-removed-without-deprecation"); }
    @Test void requiredPropertyRemovedThroughReference() throws Exception {
        mutate("required-response-removed-via-ref", n -> { object(n, "/components/schemas/Order/properties").remove("totalCents"); array(n, "/components/schemas/Order/required").remove(2); }, BLOCK, "response-required-property-removed");
    }
    @Test void optionalResponseRemoved() throws Exception {
        mutate("optional-response-removed", n -> object(n, "/components/schemas/Order/properties").remove("note"), ALLOW, "response-optional-property-removed");
    }
    @Test void requiredQueryAdded() throws Exception {
        mutate("required-query-added", n -> array(n, "/paths/~1orders~1{id}/get/parameters").add(SpecProfile.JSON.createObjectNode().put("name", "tenant").put("in", "query").put("required", true).set("schema", SpecProfile.JSON.createObjectNode().put("type", "string"))), BLOCK, null);
    }
    @Test void requiredBodyPropertyAdded() throws Exception {
        ObjectNode base = document(); ObjectNode operation = object(base, "/paths/~1orders~1{id}").putObject("post");
        operation.put("operationId", "updateOrder"); operation.set("parameters", array(base, "/paths/~1orders~1{id}/get/parameters").deepCopy());
        operation.putObject("responses").putObject("200").put("description", "updated");
        ObjectNode schema = operation.putObject("requestBody").putObject("content").putObject("application/json").putObject("schema");
        schema.put("type", "object"); schema.putObject("properties").putObject("memo").put("type", "string");
        ObjectNode next = base.deepCopy(); object(next, "/paths/~1orders~1{id}/post/requestBody/content/application~1json/schema").putArray("required").add("memo");
        check("required-body-property-added", bytes(base), bytes(next), BLOCK, null);
    }
    @Test void responseTypeChanged() throws Exception {
        mutate("response-type-changed", n -> object(n, "/components/schemas/Order/properties/id").put("type", "integer"), BLOCK, null);
    }
    @Test void requestEnumNarrowed() throws Exception {
        mutate("request-enum-narrowed", n -> array(n, "/paths/~1orders~1{id}/get/parameters/1/schema/enum").remove(1), BLOCK, null);
    }
    @Test void responseEnumExpanded() throws Exception {
        mutate("response-enum-expanded", n -> array(n, "/components/schemas/Order/properties/status/enum").add("CANCELLED"), BLOCK, null);
    }
    @Test void deprecatedEndpointStillBlocks() throws Exception {
        ObjectNode base = document(); object(base, "/paths/~1orders~1{id}/get").put("deprecated", true);
        ObjectNode next = base.deepCopy(); object(next, "/paths").remove("/orders/{id}");
        check("deprecated-operation-removed", bytes(base), bytes(next), BLOCK, "api-path-removed-without-deprecation");
    }
    @Test void deprecatedRequiredPropertyStillBlocks() throws Exception {
        ObjectNode base = document(); object(base, "/components/schemas/Order/properties/totalCents").put("deprecated", true);
        ObjectNode next = base.deepCopy(); object(next, "/components/schemas/Order/properties").remove("totalCents"); array(next, "/components/schemas/Order/required").remove(2);
        check("deprecated-required-property-removed", bytes(base), bytes(next), BLOCK, "response-required-property-removed");
    }
    @Test void normalizationPreservesActualPayloadPropertiesAndExamples() throws Exception {
        ObjectNode original = document(); object(original, "/components/schemas/Order/properties/id").put("deprecated", true);
        byte[] input = bytes(original); var prepared = new SpecProfile().prepare(input); JsonNode normalized = SpecProfile.JSON.readTree(prepared.normalized());
        assertFalse(normalized.at("/components/schemas/Order/properties/id/deprecated").asBoolean());
        assertEquals("boolean", normalized.at("/components/schemas/Order/properties/deprecated/type").asText());
        assertTrue(normalized.at("/components/schemas/Order/example/deprecated").asBoolean());
        assertTrue(original.at("/components/schemas/Order/properties/id/deprecated").asBoolean());
        assertEquals(SpecProfile.sha256(input), prepared.originalHash()); assertNotEquals(prepared.originalHash(), prepared.normalizedHash());
    }
    @Test void normalizationIsDeterministic() throws Exception {
        var first = real().analyze(BASELINE, BASELINE); var second = real().analyze(BASELINE, BASELINE);
        assertEquals(COMPLETE, first.status(), first.message()); assertEquals(ALLOW, first.decision());
        assertEquals(COMPLETE, second.status(), second.message()); assertEquals(ALLOW, second.decision());
        assertEquals(first.findings(), second.findings()); assertEquals(first.baselineAnalysisHash(), second.baselineAnalysisHash());
    }
    @Test void malformedEncodingAndNonJsonYamlTypesFail() throws Exception {
        assertEquals(INVALID, real().analyze(BASELINE, new byte[] {(byte) 0xc3, (byte) 0x28}).status());
        for (String suffix : List.of("x-extra: {1: value}", "x-extra: 2026-11-28", "x-extra: .NaN")) {
            byte[] document = (new String(BASELINE, StandardCharsets.UTF_8) + "\n" + suffix + "\n").getBytes(StandardCharsets.UTF_8);
            assertEquals(INVALID, real().analyze(BASELINE, document).status(), suffix);
        }
    }
    @Test void acyclicReferenceExpansionIsBounded() throws Exception {
        ObjectNode graph = document(); ObjectNode schemas = object(graph, "/components/schemas");
        for (int i = 0; i < 16; i++) {
            ObjectNode node = schemas.putObject("Node" + i); node.put("type", "object");
            if (i < 15) {
                ObjectNode properties = node.putObject("properties");
                properties.putObject("left").put("$ref", "#/components/schemas/Node" + (i + 1));
                properties.putObject("right").put("$ref", "#/components/schemas/Node" + (i + 1));
            }
        }
        var report = real().analyze(BASELINE, bytes(graph));
        assertEquals(UNSUPPORTED, report.status()); assertEquals(ERROR, report.decision());
        assertTrue(report.message().contains("budget"), report.message()); assertTrue(report.elapsedMillis() < 3000);
    }
    @Test void deepReferenceChainIsBounded() throws Exception {
        ObjectNode graph = document(); ObjectNode schemas = object(graph, "/components/schemas");
        for (int i = 0; i < 45; i++) {
            ObjectNode node = schemas.putObject("Chain" + i);
            if (i < 44) node.put("$ref", "#/components/schemas/Chain" + (i + 1));
            else node.put("type", "string");
        }
        var report = real().analyze(BASELINE, bytes(graph));
        assertEquals(UNSUPPORTED, report.status()); assertEquals(ERROR, report.decision());
        assertTrue(report.message().contains("depth"), report.message()); assertTrue(report.elapsedMillis() < 3000);
    }
    @Test void invalidOpenApiIsValidatedByEngine() throws Exception {
        ObjectNode n = document(); object(n, "/info").remove("title");
        var report = real().analyze(BASELINE, bytes(n)); record("invalid-openapi", report);
        assertEquals(INVALID, report.status(), report.message()); assertEquals(ERROR, report.decision()); assertCleanup();
    }
    @Test void invalidYamlAndDuplicateKeysFail() throws Exception {
        for (String text : List.of("openapi: [unclosed", "openapi: 3.0.4\nopenapi: 3.0.3\n", "{\"openapi\":\"3.0.4\",\"openapi\":\"3.0.3\"}")) {
            var report = real().analyze(BASELINE, text.getBytes(StandardCharsets.UTF_8));
            assertEquals(INVALID, report.status()); assertEquals(ERROR, report.decision());
        }
    }
    @Test void unsupportedDialectCompositionRecursionAndPolicyExtensionsFail() throws Exception {
        List<ObjectNode> cases = new ArrayList<>();
        ObjectNode dialect = document(); dialect.put("openapi", "3.1.0"); cases.add(dialect);
        ObjectNode composition = document(); object(composition, "/components/schemas/Order").putArray("allOf").addObject().put("type", "object"); cases.add(composition);
        ObjectNode recursion = document(); object(recursion, "/components/schemas/Order/properties").putObject("parent").put("$ref", "#/components/schemas/Order"); cases.add(recursion);
        for (String extension : List.of("x-sunset", "x-stability-level")) { ObjectNode n = document(); object(n, "/paths/~1orders~1{id}/get").put(extension, "2000-01-01"); cases.add(n); }
        for (ObjectNode n : cases) { var report = real().analyze(BASELINE, bytes(n)); assertEquals(UNSUPPORTED, report.status(), report.message()); assertEquals(ERROR, report.decision()); }
    }
    @Test void externalReferencesCannotFetchAndCannotInvokeEngine() throws Exception {
        AtomicInteger requests = new AtomicInteger(); HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> { requests.incrementAndGet(); exchange.sendResponseHeaders(200, 0); exchange.close(); }); server.start();
        try {
            Path marker = temporary.resolve("invoked"); Path fake = executable("touch '" + marker + "'\nexit 99\n");
            var engine = new OasdiffEngine(fake, temporary.resolve("runs"));
            for (String ref : List.of("http://127.0.0.1:" + server.getAddress().getPort() + "/schema", "file:///etc/passwd", "other.yaml#/Order")) {
                ObjectNode n = document(); object(n, "/paths/~1orders~1{id}/get/responses/200/content/application~1json/schema").put("$ref", ref);
                var report = engine.analyze(BASELINE, bytes(n)); record("external-ref-" + ref.split(":")[0], report);
                assertEquals(UNSUPPORTED, report.status()); assertEquals(ERROR, report.decision());
            }
            assertEquals(0, requests.get()); assertFalse(Files.exists(marker));
        } finally { server.stop(0); }
    }
    @Test void oversizeAliasBombAndDepthAreBounded() throws Exception {
        assertEquals(INVALID, real().analyze(BASELINE, new byte[SpecProfile.MAX_BYTES + 1]).status());
        String aliases = "a: &a [1, 2]\nb: [*a, *a]\nopenapi: 3.0.4\n";
        assertEquals(INVALID, real().analyze(BASELINE, aliases.getBytes(StandardCharsets.UTF_8)).status());
        String nested = "[".repeat(60) + "0" + "]".repeat(60);
        assertEquals(INVALID, real().analyze(BASELINE, nested.getBytes(StandardCharsets.UTF_8)).status());
    }
    @Test void unresolvedInternalReferenceFails() throws Exception {
        ObjectNode n = document(); object(n, "/paths/~1orders~1{id}/get/responses/200/content/application~1json/schema").put("$ref", "#/missing");
        assertEquals(INVALID, real().analyze(BASELINE, bytes(n)).status());
    }
    @Test void engineCrashesMalformedOutputAndUnknownSeverityFailClosed() throws Exception {
        for (String body : List.of("exit 27", "printf 'not-json'", "printf '{}'", "printf '[{\"id\":\"x\",\"text\":\"unknown\",\"level\":99}]'",
                "printf '[{\"id\":\"x\",\"text\":\"overflow\",\"level\":4294967297}]'", "printf '[{\"id\":\"\",\"text\":\"empty\",\"level\":1}]'")) {
            Path fake = executable("if [ \"$1\" = --version ]; then echo 'oasdiff version 1.41.0'; exit 0; fi\nif [ \"$1\" = validate ]; then echo '[]'; exit 0; fi\n" + body + "\n");
            var report = new OasdiffEngine(fake, temporary.resolve("runs")).analyze(BASELINE, BASELINE);
            record("engine-failure", report); assertEquals(ERROR, report.decision()); assertEquals(OasdiffEngine.Status.ERROR, report.status()); assertCleanup();
        }
    }
    @Test void wrongVersionFailsClosed() throws Exception {
        var report = new OasdiffEngine(executable("echo 'oasdiff version 0.0.1'\n"), temporary.resolve("runs")).analyze(BASELINE, BASELINE);
        assertEquals(OasdiffEngine.Status.ERROR, report.status()); assertEquals(ERROR, report.decision());
    }
    @Test void hangingProcessIsTerminatedAndCleaned() throws Exception {
        var report = new OasdiffEngine(executable("sleep 20\n"), temporary.resolve("runs"), Duration.ofMillis(150), 1024).analyze(BASELINE, BASELINE);
        record("engine-timeout", report); assertEquals(OasdiffEngine.Status.ERROR, report.status()); assertEquals(ERROR, report.decision());
        assertTrue(report.elapsedMillis() < 3000, report.message()); assertCleanup();
    }
    @Test void outputFloodIsBounded() throws Exception {
        var report = new OasdiffEngine(executable("while :; do printf 'xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx'; done\n"), temporary.resolve("runs"), Duration.ofMillis(250), 128).analyze(BASELINE, BASELINE);
        assertEquals(OasdiffEngine.Status.ERROR, report.status()); assertEquals(ERROR, report.decision()); assertTrue(report.elapsedMillis() < 3000); assertCleanup();
    }
    private Path executable(String body) throws Exception {
        Path path = Files.createTempFile(temporary, "fake-engine-", ".sh"); Files.writeString(path, "#!/bin/sh\n" + body);
        assertTrue(path.toFile().setExecutable(true)); return path;
    }
}
