package dev.nexus.spike.compatibility;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.Map;

/** Deliberately restricted profile, not an alternative OpenAPI semantic validator. */
public final class SpecProfile {
    public static final String VERSION = "nexus-oas30-normalization-v1";
    public static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_VISITS = 10_000;
    private static final int MAX_REFERENCE_DEPTH = 40;
    private static final class Traversal {
        private final Set<String> references = new HashSet<>();
        private int remaining = MAX_VISITS;
        void visit() throws Rejected {
            if (--remaining < 0) throw unsupported("Schema traversal budget exceeded");
        }
    }
    public static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(50).maxStringLength(MAX_BYTES).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final Set<String> METHODS = Set.of("get", "put", "post", "delete", "options", "head", "patch", "trace");

    public record Prepared(byte[] normalized, String originalHash, String normalizedHash) {}
    public static final class Rejected extends Exception {
        private final boolean unsupported;
        Rejected(boolean unsupported, String message) { super(message); this.unsupported = unsupported; }
        public boolean unsupported() { return unsupported; }
    }

    public Prepared prepare(byte[] original) throws Rejected {
        if (original.length == 0 || original.length > MAX_BYTES) throw invalid("Document must contain 1 to " + MAX_BYTES + " bytes");
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(original)).toString();
            JsonNode parsed;
            if (text.stripLeading().startsWith("{") || text.stripLeading().startsWith("[")) {
                parsed = JSON.readTree(original);
            } else {
                LoaderOptions options = new LoaderOptions();
                options.setAllowDuplicateKeys(false);
                options.setMaxAliasesForCollections(0);
                options.setNestingDepthLimit(50);
                options.setCodePointLimit(MAX_BYTES);
                Object value = new Yaml(new SafeConstructor(options)).load(text);
                jsonCompatible(value);
                parsed = JSON.valueToTree(value);
            }
            if (!(parsed instanceof ObjectNode root)) throw invalid("OpenAPI document must be an object");
            String dialect = root.path("openapi").asText();
            if (!Set.of("3.0.3", "3.0.4").contains(dialect)) throw unsupported("Supported OpenAPI versions: 3.0.3 and 3.0.4");
            if (!root.path("info").isObject() || !root.path("paths").isObject()) throw invalid("info and paths objects are required");
            if (root.has("webhooks")) throw unsupported("webhooks are outside the MVP profile");
            annotations(root);
            Traversal traversal = new Traversal();
            for (JsonNode pathItem : root.path("paths")) visitPathItem(root, pathItem, traversal);
            JsonNode components = root.path("components");
            for (JsonNode schema : components.path("schemas")) visitSchema(root, schema, traversal);
            for (JsonNode parameter : components.path("parameters")) visitParameter(root, parameter, traversal);
            for (JsonNode header : components.path("headers")) visitParameter(root, header, traversal);
            for (JsonNode response : components.path("responses")) visitResponse(root, response, traversal);
            for (JsonNode body : components.path("requestBodies")) visitBody(root, body, traversal);
            if (components.has("callbacks") && !components.path("callbacks").isEmpty()) throw unsupported("callbacks are outside the MVP profile");
            byte[] normalized = JSON.writeValueAsBytes(root);
            return new Prepared(normalized, sha256(original), sha256(normalized));
        } catch (Rejected rejection) { throw rejection;
        } catch (Exception exception) { throw invalid("Cannot parse bounded JSON/YAML: " + exception.getClass().getSimpleName()); }
    }

    private void visitPathItem(JsonNode root, JsonNode node, Traversal trail) throws Rejected {
        trail.visit();
        object(node); annotations(node);
        if (node.has("$ref")) { reference(root, node, trail, this::visitPathItem); return; }
        for (JsonNode parameter : node.path("parameters")) visitParameter(root, parameter, trail);
        for (String method : METHODS) {
            if (!node.has(method)) continue;
            JsonNode operation = node.get(method); object(operation); annotations(operation);
            if (operation.has("callbacks") && !operation.path("callbacks").isEmpty()) throw unsupported("callbacks are outside the MVP profile");
            for (JsonNode parameter : operation.path("parameters")) visitParameter(root, parameter, trail);
            if (operation.has("requestBody")) visitBody(root, operation.get("requestBody"), trail);
            for (JsonNode response : operation.path("responses")) visitResponse(root, response, trail);
        }
    }
    private void visitSchema(JsonNode root, JsonNode node, Traversal trail) throws Rejected {
        trail.visit();
        object(node); annotations(node);
        for (String key : Set.of("allOf", "anyOf", "oneOf", "not", "discriminator", "xml"))
            if (node.has(key)) throw unsupported(key + " is outside the MVP profile");
        if (node.has("$ref")) { reference(root, node, trail, this::visitSchema); return; }
        for (JsonNode property : node.path("properties")) visitSchema(root, property, trail);
        if (node.has("items")) visitSchema(root, node.get("items"), trail);
        if (node.path("additionalProperties").isObject()) visitSchema(root, node.get("additionalProperties"), trail);
    }
    private void visitParameter(JsonNode root, JsonNode node, Traversal trail) throws Rejected {
        trail.visit();
        object(node); annotations(node);
        if (node.has("$ref")) { reference(root, node, trail, this::visitParameter); return; }
        if (node.has("schema")) visitSchema(root, node.get("schema"), trail);
        content(root, node, trail);
    }
    private void visitBody(JsonNode root, JsonNode node, Traversal trail) throws Rejected {
        trail.visit();
        object(node); annotations(node);
        if (node.has("$ref")) { reference(root, node, trail, this::visitBody); return; }
        content(root, node, trail);
    }
    private void visitResponse(JsonNode root, JsonNode node, Traversal trail) throws Rejected {
        trail.visit();
        object(node); annotations(node);
        if (node.has("$ref")) { reference(root, node, trail, this::visitResponse); return; }
        for (JsonNode header : node.path("headers")) visitParameter(root, header, trail);
        if (node.has("links") && !node.path("links").isEmpty()) throw unsupported("response links are outside the MVP profile");
        content(root, node, trail);
    }
    private void content(JsonNode root, JsonNode node, Traversal trail) throws Rejected {
        var entries = node.path("content").fields();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (!entry.getKey().equals("application/json")) throw unsupported("Only application/json bodies are supported");
            JsonNode media = entry.getValue();
            if (media.has("schema")) visitSchema(root, media.get("schema"), trail);
            // Examples remain opaque payloads. They are never dereferenced or normalized.
        }
    }
    @FunctionalInterface private interface Visitor { void visit(JsonNode root, JsonNode node, Traversal trail) throws Rejected; }
    private void reference(JsonNode root, JsonNode node, Traversal trail, Visitor visitor) throws Rejected {
        if (!node.path("$ref").isTextual()) throw invalid("$ref must be a string");
        String ref = node.path("$ref").asText();
        if (!ref.startsWith("#/")) throw unsupported("Only internal JSON Pointer references are supported");
        if (node.size() != 1) throw unsupported("$ref siblings are outside the supported profile");
        if (trail.references.size() >= MAX_REFERENCE_DEPTH) throw unsupported("Reference depth limit exceeded");
        if (!trail.references.add(ref)) throw unsupported("Recursive references are outside the MVP profile");
        JsonNode resolved;
        try { resolved = root.at(ref.substring(1)); } catch (IllegalArgumentException exception) { throw invalid("Invalid internal reference"); }
        if (resolved.isMissingNode()) throw invalid("Unresolved internal reference: " + ref);
        visitor.visit(root, resolved, trail);
        trail.references.remove(ref);
    }
    private static void jsonCompatible(Object value) throws Rejected {
        if (value instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String)) throw invalid("YAML mapping keys must be strings");
                jsonCompatible(entry.getValue());
            }
        } else if (value instanceof Iterable<?> values) {
            for (Object item : values) jsonCompatible(item);
        } else if (value instanceof Double number && !Double.isFinite(number)) {
            throw invalid("Non-finite YAML numbers are outside JSON");
        } else if (value != null && !(value instanceof String) && !(value instanceof Number) && !(value instanceof Boolean)) {
            throw invalid("YAML values must use JSON-compatible types");
        }
    }
    private static void annotations(JsonNode node) throws Rejected {
        if (node.has("x-sunset") || node.has("x-stability-level")) throw unsupported("Sunset/stability policy overrides are not allowed");
        if (node.has("deprecated")) {
            if (!node.get("deprecated").isBoolean()) throw invalid("deprecated annotation must be boolean");
            ((ObjectNode)node).put("deprecated", false);
        }
    }
    private static void object(JsonNode node) throws Rejected { if (!node.isObject()) throw invalid("Expected an OpenAPI object"); }
    private static Rejected invalid(String message) { return new Rejected(false, message); }
    private static Rejected unsupported(String message) { return new Rejected(true, message); }
    public static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception exception) { throw new IllegalStateException(exception); }
    }
}
