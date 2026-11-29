package dev.nexus.compatibility;

/** Deterministic guidance; does not claim to generate a complete migration plan. */
public final class MigrationAdvice {
    public static final String VERSION = "nexus-migration-advice-v1";
    private MigrationAdvice() {}
    public static String forRule(String id) {
        if (id.equals("endpoint-removed") || id.startsWith("api-path-removed"))
            return "Retain the existing operation on the supported line. Introduce a replacement on a new line and migrate registered consumers before retirement.";
        if (id.contains("response") && id.contains("removed"))
            return "Preserve the response field on the supported line. Adapt consumers and verify their contracts before switching them to a new representation.";
        if (id.contains("type") || id.contains("format"))
            return "Keep the existing wire type for supported consumers. Introduce the new representation separately and update parsing with contract tests.";
        if (id.contains("required") && (id.contains("request") || id.contains("parameter")))
            return "Keep the input optional or provide compatible server behavior while consumers adopt it. Verify requests from existing consumer builds.";
        if (id.contains("enum"))
            return "Review accepted request values and consumer handling of response values. Retain supported values and test unknown-value behavior.";
        return "Review the native finding and affected operation. Preserve the supported contract and verify registered consumers before any release.";
    }
}
