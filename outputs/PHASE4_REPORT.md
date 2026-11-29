# Nexus Phase 4 — compatibility reports and consumer impact

Phase 4 adds persisted structural compatibility analysis to the registry management API. Compare two immutable revisions, inspect understandable findings and migration suggestions, identify potentially affected registered consumers, and download both the platform report and native oasdiff JSON.

Reports explicitly carry `releaseAuthorized: false`. Structural ALLOW is not consumer contract verification or permission to deploy. The release policy and Pact integration remain later phases; the report editor remains Phase 8.

## Delivered

- Flyway V3 adds immutable analysis records linked to the exact baseline/candidate revisions.
- POST `/api/v1/analyses` compares selected revisions using the pinned production oasdiff adapter; same-API cross-line comparisons are identified as migration evidence.
- Reports record original/normalized hashes, engine/policy/normalization/advice versions, timing, structural decision, normalized findings, and consumer snapshot identity.
- Successful native changelogs retain their complete original JSON, including extra engine context and locations. Invalid or incomplete results cannot masquerade as an empty successful report.
- ACTIVE and MIGRATING baseline-line bindings remain included. Their impact is conservative and explicitly unverified by contracts. Later registration changes do not rewrite older reports.
- Guidance covers common removal, type/format, required-input, and enum rules, with a safe generic fallback. It is deterministic advice, not a complete verified migration plan.
- Report retrieval, JSON attachment downloads, native-report downloads, and bounded baseline history are documented in the management OpenAPI contract and `docs/compatibility.md`.

Two comparison requests may execute at once, independently of the two upload-validation slots. Excess comparisons return 503. The native adapter retains its process deadlines, output caps, supported-profile checks, version checks, and fail-closed behavior. No database transaction spans native execution. Consumer snapshots are capped at 1000 protected bindings per attempt.

## Verification

Final combined run **`20261129T011511Z-f62733` passed** with exit code 0. All **60 automated tests** passed without backend failures/errors/skips, plus seven browser checks and the real Compose scenario. The exact image/source identities are recorded in [PHASE4_EVIDENCE.json](PHASE4_EVIDENCE.json).

| Check | Observed result |
| --- | --- |
| Backend | 52 tests: 16 existing foundation/registry, 30 promoted engine/profile cases, six new report integration tests |
| Frontend and launcher | Four tests each, plus strict frontend build |
| Real comparison | Removed `/orders` path produces BLOCK and the actual native rule `api-path-removed-without-deprecation` |
| Native export | Validated native array is retrievable; failed analysis returns 409 for unavailable raw output |
| Consumer protection | Migrating consumers remain potentially affected; contract status remains NOT_VERIFIED |
| Repeatability | Same normalized findings, guidance, hashes, and policy identifiers across repeated comparisons |
| Snapshots | Later consumer registration affects new reports without changing an existing report |
| Error evidence | Missing executable produces persisted ERROR, sanitized explanation, NOT_ASSESSED consumers, and no raw-success claim |
| Engine failures | Timeout, crash, malformed JSON, unknown severity, wrong version, and output overflow fail closed |
| Unsupported inputs | Unsupported dialects, reference cycles/expansion, external references, malformed input, and policy bypasses reject explicitly |
| Persistence | Report and original specification survive application restart and container recreation |
| Runtime | Database outage/recovery, loopback boundary, and production-browser checks pass |

The original 30 adapter tests now execute against the production adapter under the backend test runner. This is current regression coverage, not a claim that all four Phase 1 modules were rerun. Initial integration attempts failed because the new test expected a different native rule ID; the assertion was corrected against observed engine output. Failed attempts remain recorded separately.

## Run and use

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase4.sh
./scripts/dev.sh up
```

The application is available at http://localhost:9080. See `docs/registry.md` to register inputs, then `docs/compatibility.md` to compare them and interpret decisions. `api/nexus.openapi.json` describes both surfaces. Analysis operations are currently HTTP/JSON functionality; the existing UI remains the live connection overview.

Verification uses a unique disposable Compose project. It registers a baseline, a removed-path candidate, and a consumer; obtains a real BLOCK report; checks native findings and repeatability; and recreates containers to verify persisted evidence. It removes only its own resources. Host verification is exercised on macOS ARM64; full cross-platform execution remains unverified.

The running workspace was upgraded from schema V2 to V3 using the verified image, without resetting the database. Its installation identity is preserved. [Example compatibility report](PHASE4_SAMPLE_REPORT.json) was produced by the disposable acceptance scenario: GET `/orders` removal is blocked, invoice is potentially affected, and contract verification remains NOT_VERIFIED.

## Remaining limits and handoff

The analysis covers one selected pair. It does not aggregate every supported baseline or verify provider behavior. Consumer impact covers the entire baseline line until narrower bindings exist. No-structural-findings is not a consumer-safety guarantee.

Attempts are synchronous, terminal, and immutable. A lost response may require a retry that creates another attempt; no durable job queue, request idempotency, or resumable execution is claimed. Native process deadlines apply separately to each invocation. Raw output is retained only for fully validated successful comparisons; infrastructure failures expose a safe explanation rather than arbitrary stderr.

Next is Phase 5: real consumers, local Pact registration, and provider verification evidence. Do not confuse those contract results with potential structural impact. The later release gate must revalidate current registrations and all required evidence rather than trusting an old report in isolation.

Interview walkthrough preparation remains excluded. No Git operations or publication occurred.
