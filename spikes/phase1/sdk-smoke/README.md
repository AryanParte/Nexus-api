# Phase 1 generated Java client

OpenAPI Generator 7.28.0 generates a native Java HTTP client from `../api/spike.openapi.yaml`. Generated files remain under `target/`; handwritten tests live in `src/test/`. The fixture API validates generation, compilation, typed deserialization, and HTTP error propagation. The final management API is a later phase.

From the workspace root, with the provider running:

```sh
scripts/mvn-phase1.sh -f spikes/phase1/sdk-smoke/pom.xml test -Dprovider.url=http://127.0.0.1:18081
python3 spikes/phase1/sdk-smoke/check-regeneration.py
```

For a provider configured with PostgreSQL 17, add `-Ddatabase.expected=true` to assert the real database query result. Without that option, the test expects the unconfigured provider's 503 response as a typed `ApiException`.

The SDK independently pins Jackson 2.21.8, Jackson annotations 2.21, Jakarta annotations 3.0.0, and JUnit 5.12.2. It does not inherit Spring's BOM. Generator options select the native JDK HTTP client, Jackson 2, Jakarta annotations, no nullable-wrapper library, tolerant unknown properties, an unknown enum fallback, and no generation timestamps. The source does not contain enums, so enum fallback configuration is recorded but not behaviorally exercised here.

The generated native client's `setBasePath` takes a URL path, not a complete URL. The live test parses the configured URL and sets scheme, host, port, and path independently. This matters when running an ephemeral provider rather than the specification's example port.

`check-regeneration.py` generates two separate output trees and compares SHA-256 hashes of every generated Java source. It fails if either tree is empty or differs and writes `target/regeneration-evidence.json`. It uses no Git commands and publishes nothing.

Observed Phase 1 evidence on Temurin 25.0.5.1: the two SDK tests passed against a real Spring provider (including the unconfigured-database error path and extra-response-property tolerance), and all 15 generated Java source files matched byte for byte across two generations. The positive database path is verified by the combined runner with `database.expected=true`; the SDK smoke alone does not establish database connectivity.
