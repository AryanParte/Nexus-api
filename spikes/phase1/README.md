# Nexus Phase 1 integration proof

This spike verifies the toolchain before building the registry and release platform. It contains a real Spring HTTP provider, PostgreSQL probe, consumer-driven Pact contracts, a generated Java client, and a bounded oasdiff adapter. It does not implement the registry, UI, release gate, or deployment workflow.

All work stays local. No Git operations or publishing are required. Interview walkthrough preparation is excluded; the checks below are engineering acceptance tests.

## Run the complete proof

Prerequisites: macOS ARM64, Python 3.11 or newer, and a running Docker daemon. The first run needs network access to download public dependencies. The current local JDK bootstrap intentionally supports this host only; broader host setup belongs to the foundation phase.

From the workspace root:

```sh
python3 scripts/bootstrap-phase1.py
./scripts/verify-phase1.sh
```

The bootstrap verifies pinned archive checksums before extracting tools under `work/toolchains/`. Maven dependencies stay under `work/m2/repository/`; it does not replace the system JDK or install Maven globally. Use `scripts/mvn-phase1.sh` for individual module commands. `toolchain-env.sh` must be sourced from Bash, not Zsh.

The verification runner builds/tests the modules, starts a disposable PostgreSQL container, launches valid and deliberately broken Spring providers on loopback ports, exercises the generated client and real Pact HTTP verifier, and cleans up its own processes/container on normal completion or error. It uses one provider JAR for both behavior configurations and preserves the generated consumer contracts between verification runs.

Expected negative Pact checks produce failed Maven runs internally. The overall runner succeeds only when their structured evidence confirms the intended failures. A network error or an unrelated build failure cannot substitute for the expected consumer mismatch.

## What is verified

- oasdiff rule behavior against real specifications, safe profile normalization, rejected unsupported input, and bounded subprocess failures.
- Spring Boot startup and actual HTTP serialization on Java 25.
- PostgreSQL 17.12 connectivity through JDBC and the generated Java client.
- Two real consumer tests producing local Pact V3 contracts.
- Two passing provider interactions on the valid implementation.
- Invoice failure and fulfillment success when the provider returns the wrong money-field type.
- Empty/missing contract directories fail rather than passing with zero interactions.
- Generated Java source compiles, calls the real provider, handles an HTTP error, tolerates an additive field, and regenerates identically.
- Linux ARM64 and AMD64 oasdiff binaries start in Docker; the full Java/fixture suite runs on macOS ARM64.

## Modules

| Path | Responsibility |
| --- | --- |
| `compatibility/` | OpenAPI profile, normalization, CLI adapter, real-engine and process-fault tests |
| `contracts/` | Invoice/fulfillment client code, consumer tests, selection guard, standalone HTTP verification |
| `provider/` | Spring HTTP fixture and JDBC connectivity probe |
| `sdk-smoke/` | Generated native Java client and live HTTP tests |
| `api/` | Small source OpenAPI contract for SDK generation |
| `toolchain-lock.json` | Download URLs, checksums, versions, and PostgreSQL image digest |

Boot dependency management stays in the provider. Pact and SDK modules have explicit independent JUnit/Jackson dependencies. There is no common Boot parent that could silently substitute JUnit 6 for Pact's tested JUnit 5 combination.

## Evidence and limits

Every complete-run attempt writes its own logs and JSON under `work/evidence/phase1/<run-id>/`. `work/evidence/phase1-latest.json` points to that attempt's summary. Check the summary's `status`; the mere presence of a directory is not success. Evidence includes original contract hashes, provider JAR hash, behavior configuration fingerprint, actual database version, test counts, regeneration hashes, and Maven artifact checksums.

The application-level release gate is not present yet. Phase 1's `ALLOW`/`BLOCK` names describe only structural compatibility policy. The local Pact summary is not Pact Broker `can-i-deploy` or independently attested deployment evidence. Linux binary startup does not establish full cross-platform application compatibility. Performance measurements here characterize tiny fixtures, not production throughput.

The current result and remaining work are recorded in the user-facing Phase 1 report and project-state document under `outputs/`.
