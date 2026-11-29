# Nexus Phase 1 results

Phase 1 is complete. The selected Java toolchain works with the real compatibility engine, Pact verifier, Spring HTTP provider, PostgreSQL, and generated native Java client. The final combined verification passed on November 28, 2026, America/New_York.

This is an integration proof. The registry, production backend, interface, persistent release gate, and full migration workflow remain future phases. Interview walkthrough preparation has been removed from scope, as requested.

## Observed results

| Check | Result |
| --- | --- |
| Compatibility adapter and profile | 30 tests passed, no failures or skips |
| Spring provider HTTP tests | 2 tests passed |
| Real consumer tests and contract-selection guards | 7 tests passed |
| Generated Java client tests | 2 tests passed; executed with a real database and separately against the expected HTTP error path |
| Normal provider Pact verification | Both consumer interactions passed |
| Deliberately broken provider | Invoice failed on the exact `totalCents` string-versus-integer mismatch; fulfillment passed |
| Empty and missing contract folders | Both were rejected, with zero interactions and explicit failed evidence |
| PostgreSQL connection | JDBC reached PostgreSQL 17.12 and returned the expected query result, 42 |
| SDK regeneration | All 15 generated Java source files were byte-for-byte identical across two generations |
| Linux engine packaging | ARM64 and AMD64 binaries both started successfully in Docker |

There are 41 passing test methods across the four modules. Separate provider-verification runs include deliberate failures; the complete command succeeds only when those failures match their expected structured evidence. It checks the precise invoice body mismatch, aggregate result, interaction counts, unchanged Pact hashes, and provider identity. An unrelated test or network failure cannot satisfy the negative scenario.

The final run is `20261129T004449Z-72ba89`; its UTC timestamp corresponds to the evening of November 28 in the user's timezone. [Machine-readable evidence](PHASE1_EVIDENCE.json) preserves the run summary, toolchain lock, source hashes, compatibility reports, and Pact results. Full command logs, resolved dependency trees, and downloaded Maven artifact checksums remain in the local `work/evidence/phase1/20261129T004449Z-72ba89/` directory.

## Verified dependency selection

| Component | Selected version |
| --- | --- |
| Java | Eclipse Temurin 25.0.5.1+2 LTS |
| Maven | 3.9.11 |
| Spring Boot | 4.1.3 |
| PostgreSQL | 17.12 Alpine image, pinned by SHA-256 digest |
| PostgreSQL JDBC | 42.7.15 |
| oasdiff | 1.41.0, archive checksums pinned for macOS and both Linux architectures |
| Pact JVM | 4.6.15 |
| Standalone JUnit | 5.12.2 |
| OpenAPI Generator | 7.28.0, Java `native` client |
| Compatibility JSON/YAML | Jackson Databind 2.22.4 and SnakeYAML 2.7 |
| Contract JSON | Jackson BOM 2.18.9 |
| SDK JSON | Jackson 2.21.8, annotations 2.21 |

Java 21 fallback was not needed. Boot's managed test dependencies remain confined to its provider module. The Pact and SDK modules explicitly use their own JUnit/JSON dependency sets; the observed working combination does not depend on forcing those libraries into Boot's dependency graph.

The exact download URLs, hashes, and PostgreSQL digest are recorded in `spikes/phase1/toolchain-lock.json`. Resolved dependency trees identify active dependencies; the Maven checksum inventory covers downloaded artifacts, including build plugins and dependencies fetched during earlier spike iterations.

## Compatibility policy established

The real engine confirms that removed operations, removed required response properties, newly required request inputs, incompatible response types, narrowed request enums, and expanded response enums block under the selected policy. Added endpoints and optional request parameters are informational.

Optional response-field removal is informational in the pinned engine. It remains visible and must still be checked against real consumer contracts in the eventual release gate. Structural allow is not a release authorization.

Deprecation does not waive support. The adapter normalizes actual OpenAPI deprecation annotations in analysis copies, preserves original inputs and ordinary payload properties named `deprecated`, and rejects sunset/stability extensions that could weaken the policy. Removing a deprecated endpoint or required field still blocks.

The supported profile is self-contained OpenAPI 3.0.3/3.0.4 with common REST/JSON schemas and internal JSON Pointer references. External references, unsupported dialects, recursive/composed schemas, XML, callbacks, response links, and reference siblings are rejected explicitly. Strict parsing and traversal bounds prevent unbounded YAML/reference expansion.

Process failures, timeouts, excessive output, wrong binary versions, malformed output, and unknown severity values return errors rather than allowing a change. Tests prove rejected external references trigger neither a network fetch nor engine invocation. The adapter invokes the real engine for validation and comparison; it does not implement its own schema-diff algorithm.

## Reproduce locally

From the project workspace, with Docker running:

```sh
python3 scripts/bootstrap-phase1.py
./scripts/verify-phase1.sh
```

The first command installs checksum-pinned tools inside `work/toolchains/`. The second builds and tests all four modules, uses disposable loopback services, validates the positive and negative cases, and writes a new evidence directory. Maven caches stay in `work/m2/repository/`; the system Java installation is unchanged.

The host bootstrap currently targets macOS ARM64 with Python 3.11 or newer. The full suite was run on that host. Linux checks establish engine binary startup, not full Java/application portability. Initial downloads require internet access; no project code, specifications, or results are published.

All temporary providers and the PostgreSQL containers created for this phase were stopped and removed. Existing unrelated Docker services were left intact.

## Files and lessons for the next phase

Reusable spike code is under `spikes/phase1/`: compatibility adapter/profile, actual consumer clients and Pact tests, a Spring fixture provider, a generated-client module, and source OpenAPI. Each module has its own README. Shared bootstrap and verification helpers are under `scripts/`.

The spike resolved several concrete integration details: oasdiff uses `--version`; actual rule identifiers differ from guessed names; the generated native client's base-path setter accepts a path rather than a full URL; and Pact's module must retain independent test dependency management. These are now encoded in the implementation and its tests.

The fixture provider exposes probe endpoints and a deliberate broken mode for testing. It is not the final Nexus backend. The standalone adapter has per-subprocess time/output bounds but no server-level concurrency limit or durable raw-report storage yet. Pact evidence is local and caller-identified; the immutable-image release workflow remains Phase 6/10 work.

Phase 2 is ready to start: establish the backend foundation, PostgreSQL/Flyway persistence, readiness, local Compose setup, and the frontend development shell. Reuse the verified modules and constraints rather than rebuilding the experiments. No Git operations or publication have been performed.
