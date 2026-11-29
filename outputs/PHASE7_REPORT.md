# Nexus Phase 7 — Java management SDK

Phase 7 delivers a reusable generated Java management SDK, a standalone usage example, and deterministic generation checks. No backend schema or deployment behavior changed.

## Delivered

- `sdk/java`: independently managed `dev.nexus:nexus-management-sdk:0.1.0-SNAPSHOT`, generated from the management OpenAPI contract with the Phase 1 verified OpenAPI Generator 7.28.0 Java/native configuration.
- Five API groups: Registry, Compatibility, Contracts, Releases, and Runner. The Java `Consumer` model is mapped to `RegisteredConsumer` to avoid a collision with the Java functional interface, without changing wire JSON.
- Small handwritten configuration/problem helpers, separate from generated sources: explicit positive timeouts, redirect prevention, structured error parsing, and optional runner credentials scoped to the configured authority and runner routes.
- `examples/sdk-usage`: a standalone Java application whose only direct dependency is the SDK. It registers specifications and consumers, obtains compatibility reports and a blocked release decision, downloads the original specification, exercises exact retries, and handles real HTTP errors.
- `scripts/generate-sdk.py --check`: three clean generation passes with complete path/hash comparison, without Git. Full verification also checks the compiled source inventory against this proof.
- `scripts/sdk-example.sh` and `scripts/verify-phase7.sh`: convenient local usage and a disposable full acceptance workflow.
- [SDK guide](../docs/sdk.md): build/run instructions, code examples, API groups, errors, unknown enums, retries, credential boundaries, and independent local reuse.

Generated output stays under `sdk/java/target`; no generated files require manual edits. The module POM, OpenAPI contract, and helpers are the maintained sources. Generation emits Java runtime files rather than a competing build/publication project.

## Verification

Final combined run **`20261129T014546Z-e298fe` passed**. [PHASE7_EVIDENCE.json](PHASE7_EVIDENCE.json) preserves source hashes, generator inputs, generated-source hashes, artifact hashes, dependency inventories, real HTTP results, Pact output, and browser/recovery evidence.

**94 automated tests passed**:

- 70 backend tests.
- Six new SDK transport/configuration tests.
- Seven consumer/selection tests and two provider tests.
- Four frontend tests and five launcher tests.

Backend, SDK, and consumer/provider test reports contain no failures, errors, or skips. The Java usage example is a separate real HTTP acceptance check, not counted as a JUnit test. Seven browser checks and real Pact/Compose checks are additional.

The SDK tests exercise fixed-length non-ASCII JSON, timestamps and additional response fields, HTTP error status/body/headers, problem parsing, scoped runner credentials, disabled redirects, changed-destination rejection, unknown enum fallback, nullable fields, exact downloads, and configuration validation.

All **56 generated Java sources** are byte-identical across three clean generations and match the source set compiled in the clean reactor build. Handwritten/build/specification inputs remained unchanged throughout the final run. The SDK and standalone example compile without backend, Spring Boot, or Pact dependencies. SDK runtime dependencies are Jackson 2 and Jakarta annotations; JUnit is test-only.

## Real HTTP example

Against the disposable Spring/PostgreSQL instance, the example:

1. Creates a fresh draft API/version and uploads an immutable baseline.
2. Repeats the upload and confirms HTTP 200 with the same revision identity.
3. Downloads and compares the exact original specification bytes.
4. Registers a consumer binding, reads nullable selection state, and confirms a self-comparison ALLOW.
5. Removes the endpoint in a proposed revision and receives a COMPLETE/BLOCK report with findings and potential consumer impact.
6. Reads typed and native reports, obtains a release BLOCK with explicit reasons, and verifies decision retry/readback and UUID manifest mapping.
7. Handles HTTP 404 NOT_FOUND, 400 INVALID_REQUEST, 409 STALE_REVISION, and 403 RUNNER_REQUIRED through `ApiException` and structured problems.
8. Persists the blocked decision across container recreation.

[PHASE7_SAMPLE_SDK_RESULT.json](PHASE7_SAMPLE_SDK_RESULT.json) contains the real output. This intentionally unverified draft candidate uses placeholder image/configuration values and cannot authorize activation. The ordinary Phase 6 real Pact scenario also reruns: normal behavior receives ALLOW; removed-money and unchanged-spec/wrong-type behavior receive BLOCK; competing claims are rejected and the successful reservation is cancelled.

## Reproduce

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase7.sh
```

For focused SDK work:

```sh
./scripts/mvn-local.sh -pl sdk/java,examples/sdk-usage -am clean verify
python3 scripts/generate-sdk.py --check
./scripts/sdk-example.sh
```

The standalone example targets the running local instance by default and creates new draft registry data, invalidating existing release evidence under the global epoch policy. The full verifier uses a disposable project instead. See the SDK guide before using the example against an installation with an outstanding release attempt.

The existing workspace remains available at **http://localhost:9080**, with the same installation identity and schema V5. No migration or database reset was needed for Phase 7. Disposable test resources were cleaned; unrelated Docker projects were untouched. Raw verification artifacts remain under `work/evidence/phase7/20261129T014546Z-e298fe/`.

## Limits and next phase

The SDK does not turn structural ALLOW or HTTP success into release authorization. Unknown enum values map to a sentinel and require explicit handling. There is no automatic application-level mutation retry, pagination loop, or deployment orchestration. Credentials are supplied explicitly by the trusted caller; no `.env` reading, browser token injection, or remote publication is performed by the SDK.

Java 25/macOS ARM64 is the verified host setup. Other-language SDKs, hosted distribution, and broad cross-platform testing are outside this phase. Generator/runtime versions remain deliberately pinned to the verified combination.

Phase 8 is the functional registry, comparison, consumer, and release interface. It has not started. Actual provider activation remains Phase 10. Interview walkthrough preparation remains excluded.

No Git operations, package publishing, or remote publication occurred.
