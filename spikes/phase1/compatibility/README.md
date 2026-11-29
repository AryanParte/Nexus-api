# Phase 1 compatibility proof

This standalone Java module proves the pinned oasdiff integration and a restricted input policy. It does not implement the registry, HTTP API, consumer mapping, or final release gate.

From the workspace root, after bootstrapping the local toolchain:

```bash
scripts/mvn-phase1.sh -f spikes/phase1/compatibility/pom.xml clean test \
  -Doasdiff.binary="$PWD/work/toolchains/oasdiff/oasdiff"
```

The real-engine tests require an executable binary; they never silently skip. Surefire writes test results under `target/surefire-reports/`. Representative reports are saved to `target/compatibility-evidence.json`; that evidence is useful only alongside a successful test result because it is also written after a failed run.

## Tested dependencies

| Component | Pinned version |
| --- | --- |
| JDK | Temurin 25.0.5.1+2 LTS |
| Maven | 3.9.11 through the workspace helper |
| oasdiff | 1.41.0 |
| Jackson Databind | 2.22.4 |
| SnakeYAML | 2.7 |
| JUnit Jupiter | 5.12.2 |
| Maven Compiler / Surefire | 3.14.1 / 3.5.4 |

The engine binary checksum is in `../toolchain-lock.json`. This module imports no Spring Boot BOM.

## Observed engine behavior

These outcomes come from real oasdiff 1.41.0 processes, after Nexus normalization and separate semantic validation. Level 1 is informational; levels 2 and 3 block under `nexus-conservative-v1`.

| Change | Native rule | Level | Structural decision |
| --- | --- | --- | --- |
| Identical 3.0.3 or 3.0.4 document | No findings | — | Allow |
| Equivalent YAML and JSON | No findings | — | Allow |
| Endpoint added | `endpoint-added` | 1 | Allow |
| Optional query parameter added | `new-optional-request-parameter` | 1 | Allow |
| Entire operation path removed | `api-path-removed-without-deprecation` | 3 | Block |
| Required response property removed through a reference | `response-required-property-removed` | 3 | Block |
| Optional response property removed | `response-optional-property-removed` | 1 | Allow |
| Required query parameter added | `new-required-request-parameter` | 3 | Block |
| Request body property becomes required | `request-property-became-required` | 3 | Block |
| Response field type changed | `response-property-type-changed` | 3 | Block |
| Accepted request enum narrowed | `request-parameter-enum-value-removed` | 3 | Block |
| Possible response enum expanded | `response-property-enum-value-added` | 3 | Block |
| Deprecated operation or required field removed | Same removal rules after normalization | 3 | Block |

An optional-field removal can still break a real consumer. This module's structural allow is not a release authorization; the later platform must also require consumer verification.

## Supported profile and boundaries

Accept OpenAPI 3.0.3/3.0.4 encoded as UTF-8 JSON or JSON-compatible YAML, with ordinary REST operations, JSON request/response bodies, object/array/scalar schemas, enums, and internal JSON Pointer references. The engine performs semantic OpenAPI validation after profile preparation; this Java traversal is not a replacement specification validator.

Reject external/relative-file references, unsupported dialects, recursive schemas, composition (`allOf`, `anyOf`, `oneOf`, `not`), discriminators, XML, callbacks, response links, non-JSON body media types, and `$ref` siblings. Fragment pointers must resolve directly; percent-encoded pointer fragments are not expanded by this spike.

The `nexus-oas30-normalization-v1` policy sets actual OpenAPI deprecation annotations to false in analysis copies, leaving uploaded bytes untouched. Ordinary payload properties named `deprecated` and example payloads remain intact. Reject `x-sunset` and `x-stability-level` policy overrides on traversed OpenAPI objects. Reports retain original and normalized hashes; they do not equate normalized source positions with original YAML positions.

Input limits are 1 MiB, parser nesting depth 50, zero YAML collection aliases, at most 40 nested references, and 10,000 traversal visits per document. Invalid UTF-8, duplicate keys, non-string YAML keys, implicit YAML timestamp objects, and non-finite YAML numbers fail explicitly. A reference DAG cannot force unlimited expansion even when it contains no cycle.

## Process and failure handling

The adapter uses an argument array, fixed flags, generated filenames, isolated temporary directories, an explicit empty engine configuration, and no inherited `OASDIFF_*` environment variables. It checks `--version`, validates both inputs, then runs `changelog --format json` with external references disabled.

Each subprocess has a 10-second timeout and separate 2 MiB stdout/stderr ceilings. This is a per-command limit; one analysis invokes up to four commands. No concurrency limiter exists in this standalone spike; that belongs to the later backend integration.

Invalid/unsupported inputs, engine crashes, timeouts, output floods, malformed output, wrong binary versions, and unknown/overflowing severities cannot produce allow. Temporary directories are removed after completed and failed execution. Tests use a local HTTP trap and a sentinel executable to prove rejected external references cause neither network requests nor process invocation.

The suite contains 30 test methods, including positive real-engine cases and grouped malformed-input/process-fault cases. It does not claim exhaustive OpenAPI analysis, sandbox the Go process at OS level, or persist complete raw engine reports. Those limitations are explicit inputs to the later backend phase.
