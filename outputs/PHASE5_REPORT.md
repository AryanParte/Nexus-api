# Nexus Phase 5 — real consumer contracts and verification evidence

Phase 5 adds real consumer-generated Pact contracts, immutable contract registration, a standalone provider-verification workflow, and persisted verification evidence. The reference consumers/verifier retain their independently managed Pact/JUnit dependencies; the main backend does not execute uploaded code or control Docker.

## Delivered

- Invoice and fulfillment Java clients, shared HTTP transport, and consumer tests that generate Pact V3 files through actual client/domain behavior.
- A separate stateless Orders provider with normal, removed-money, and wrong-type fixture modes, packaged once into a pinned-JRE image.
- Flyway V4 contract/evidence storage, exact original bytes and SHA-256 hashes, consumer source/build fingerprints, interaction counts, binding revisions, relational selection records, and database-enforced immutability.
- Management endpoints to register/list/download contracts and record/list/download verification reports.
- A fixed local runner that checks the actual Docker image ID and behavior-configuration hash, downloads exact registered contracts, invokes the real Pact verifier, validates expected positive/negative results, and records evidence through HTTP.
- Consistency checks for provider identity/name, verifier version, selected contract hashes, exact nonzero interaction coverage, unique outcomes, aggregate result, and protected binding/line relationships.

Every persisted verification has `evidenceTrust: LOCAL_RUNNER_ATTESTATION` and `releaseAuthorized: false`. The backend validates consistency; it cannot independently prove a caller ran Pact. This is the explicit trusted-local-runner boundary for the MVP. Release authorization and current required-selection enforcement remain Phase 6.

## Demonstrated behavior

| Provider mode | Structural result | Invoice verification | Fulfillment verification |
| --- | --- | --- | --- |
| normal | ALLOW | PASS | PASS |
| removed-money | BLOCK | FAIL: missing totalCents | PASS |
| wrong-type, unchanged specification | ALLOW | FAIL: totalCents string instead of integer | PASS |

The wrong-type case demonstrates why a clean OpenAPI comparison cannot replace consumer verification. Both negative cases require the actual money-field mismatch, exact interaction coverage, and a failing verifier exit; unrelated infrastructure failures cannot satisfy the demonstration.

Empty and missing selections are rejected. Contract files remain unchanged across all provider runs. The same built provider image is used for all modes, with an independently hashed behavior configuration for each mode. No provider-state mutation endpoint is exposed.

## Verification and evidence

Final combined run **`20261129T012455Z-22edb9` passed** with exit code 0. All 74 automated tests passed; backend/example tests had no failures, errors, or skips. The source hashes, actual image identities, native verifier output, and upgrade checks are preserved in [PHASE5_EVIDENCE.json](PHASE5_EVIDENCE.json). The complete suite includes:

- 57 backend tests, including five new PostgreSQL-backed contract/evidence tests.
- Seven real-consumer/selection tests in the independently managed Pact module.
- Two provider fixture tests.
- Four frontend tests and four launcher tests.
- Seven browser checks and semantic validation of the management OpenAPI contract.
- Real positive and expected-negative Pact HTTP verification, rejected empty/missing selections, persisted evidence across container recreation, and database outage/recovery.

The automated unit/integration test total is **74**, plus browser/Compose checks and separate provider-verification runs. Expected negative Pact runs exit nonzero and count as successful scenario checks only when their precise evidence matches expectations. Historical Phase 1 modules remain unchanged and are not included as rerun in this count.

## Run and use

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase5.sh
./scripts/dev.sh up
```

Nexus remains at http://localhost:9080. Read `docs/contracts.md` for API shapes, standalone runner usage, immutable build semantics, trust limits, and reproduction. `api/nexus.openapi.json` includes the new operations. The contract/verification editor remains later UI work; these capabilities are exposed through HTTP and downloadable JSON.

The verification command uses its own disposable Nexus/PostgreSQL project and fixed local provider containers. It removes those containers and its database volume, leaving the user's running workspace and unrelated Docker projects alone. Built provider images and evidence are retained locally for inspection. No hosted Pact Broker, registry publishing, or paid cloud service is required. Full verification is exercised on macOS ARM64.

The running workspace was upgraded from schema V3 to V4 using the verified image, without resetting its database. Installation identity is preserved. [Example verification evidence](PHASE5_SAMPLE_VERIFICATION.json) captures the unchanged-spec/wrong-runtime-type failure from the disposable acceptance scenario.

## Limits and next phase

Registration validates the bounded V3 HTTP envelope and identities; the Pact library remains responsible for matcher semantics. The reference verifier deliberately requires invoice-worker and fulfillment-worker for OrdersProvider. Supporting additional consumers/providers requires extending that fixed selection and its tests; no arbitrary provider URLs, state callbacks, commands, or code uploads are executed by Nexus.

PASS covers only the named interactions, image/configuration, and contract selection. FAIL can include response mismatches or transport failures; inspect native details. Incomplete/no-interaction evidence is rejected by the API and preserved as local runner failures, rather than stored as a misleading successful verification.

Consumer build hashes in this phase fingerprint source/build inputs. Verification evidence is a consistency-checked local attestation, not a signed proof. Phase 6 must enforce the trusted release-runner boundary, all required active/migrating consumers, current registration revisions, complete served-line/spec identity, and rejection of stale/missing/failed evidence. Publishing, activation, consumer migration completion, and retirement are still unavailable.

Interview walkthrough preparation remains excluded. No Git operations or remote publication occurred.
