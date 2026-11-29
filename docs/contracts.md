# Consumer contracts and provider verification

The reference Orders provider and real Java consumers live under `examples/orders-provider` and `examples/consumers`. Invoice reads integer `totalCents` and currency to format an amount. Fulfillment reads ID/status to choose a dispatch instruction. Their JUnit consumer tests exercise these clients against Pact mock servers and generate Pact V3 HTTP files. Contracts are not regenerated from candidate provider schemas.

The consumer/verifier Maven module retains its own Pact 4.6.15, JUnit 5.12.2, and Jackson dependency management. It does not inherit Spring Boot's JUnit 6 dependencies. The provider is a separate Spring application with a fixed deterministic order 42; it has no database, arbitrary state-setup route, or remote dependency.

## Run the legacy verification fixture

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase5.sh
```

The complete verification builds/tests all modules, starts a disposable Nexus/PostgreSQL stack, generates the consumer Pacts, registers exact contracts, and builds the provider image once. It runs three isolated containers from that exact image with different documented behavior settings:

| Mode | Structural comparison | Pact invoice | Pact fulfillment |
| --- | --- | --- | --- |
| normal | ALLOW, same spec | PASS | PASS |
| removed-money | BLOCK, required response field removed | FAIL on missing totalCents | PASS |
| wrong-type | ALLOW, unchanged spec | FAIL on runtime totalCents type | PASS |

Failures are expected only when nonzero verifier exit, exact consumer outcomes, nonzero/exact interaction counts, and a totalCents mismatch agree. A random process failure cannot satisfy the negative cases. Empty and missing selections must exit nonzero and never report PASS.

To run the scenario against an already-running local Nexus after building current modules:

```sh
./scripts/mvn-local.sh clean verify
python3 scripts/pact_runner.py --base-url http://127.0.0.1:9080
```

The Python runner invokes the workspace Maven wrapper, which selects the verified toolchain. It accepts only a loopback Nexus origin and chooses its own fixed provider build, image, loopback ports, and generated contract set. It registers a uniquely named demo API per run and reuses the two named consumer identities. Evidence is written under `work/evidence/pact/<run>/`; scenario-created registry records remain for inspection. All provider containers are removed in normal completion or failure cleanup. Built local images and evidence remain available for inspection. It never runs arbitrary uploaded code or lets the backend control Docker.

## Registry API

All mutation requests use the existing Nexus header/origin/content-length protections. The machine-readable API is `api/nexus.openapi.json`.

- `POST /api/v1/contracts`: `{bindingId, consumerBuild, pact}`. `consumerBuild` is a SHA-256 fingerprint of the consumer source/build inputs; `pact` is the original JSON text. The example runner computes the fingerprint from its actual module sources and POM.
- `GET /api/v1/contracts/{id}`: immutable metadata, original SHA-256, interaction count, consumer/provider names, binding and build identity.
- `GET /api/v1/contracts/{id}/content`: exact registered JSON bytes.
- `GET /api/v1/bindings/{id}/contracts`: bounded contract history.
- `POST /api/v1/verifications`: `{lineId, contractIds, providerImageId, configurationHash, evidence}`. `evidence` contains the standalone verifier's JSON text.
- `GET /api/v1/verifications/{id}` and `/report`: persisted verification report or JSON attachment.
- `GET /api/v1/lines/{id}/verifications`: bounded verification history.

Lists use limit 1–100 and offset 0–10000. Registration and verification creation return 201. Repeating the exact binding/build/contract returns the existing contract ID, also with 201; changing bytes for an existing binding/build returns 409. A new consumer build can register a new contract. Registration increments the binding revision to make later evidence invalidation possible. Contracts and verification reports are immutable in PostgreSQL.

Contract registration validates a strict, bounded JSON envelope: Pact V3 HTTP only, matching registered consumer name, bounded provider name, 1–100 uniquely described interactions, and request/response metadata. It does not claim complete Pact semantic validation. The real Pact library owns matcher interpretation and provider verification. The legacy verifier requires invoice-worker and fulfillment-worker for OrdersProvider. The release runner selects a nonempty explicit subset for each version and verifies exactly its currently protected consumers; arbitrary plugin/message contracts and generic provider execution are outside this demo.

## Evidence identity and validation

The legacy runner pins execution to the actual Docker image ID and hashes the canonical behavior configuration `{"ORDERS_MODE":"<mode>"}`. The provider's health response confirms the selected mode. Verification records include the exact registered contract selection, original hashes, consumer build hashes, binding revisions/states, provider image/configuration identity, Pact version, expected/executed/passed counts, and per-interaction results.

Before storing evidence, Nexus checks provider name/identity, verifier version, exact inventory membership and hashes, contract interaction counts, unique outcomes matching every registered interaction, aggregate consistency, and protected bindings on the selected line. Missing/zero/mismatched selections return validation errors and cannot become a passing verification. An unregistered or unselected contract cannot be silently added to the result. ACTIVE and MIGRATING bindings are both accepted and captured.

`PASS` means the submitted selected interactions passed. `FAIL` means one or more selected verifications failed; inspect native failure details to distinguish a response mismatch from transport failure. Complete native verification failures may be stored; incomplete/no-interaction evidence is rejected and retained only in the runner's local failure logs. A report is never a blanket guarantee for unselected consumers or untested application behavior.

## Trust boundary and release integration

Every report has `evidenceTrust: LOCAL_RUNNER_ATTESTATION` and `releaseAuthorized: false`. The backend checks evidence consistency but cannot cryptographically prove that a local caller ran Pact. It does not execute supplied provider URLs, Maven commands, or uploaded code. The existing single-developer local access boundary applies; an untrusted public user could fabricate an internally consistent attestation, so this interface is not public-deployment authorization.

Phase 6 adds a credentialed `/runner/verifications` endpoint, explicit required-contract pins, whole-manifest and registry-epoch binding, and an independent release decision. Public verification reports cannot satisfy that gate. See [release policy and recovery](releases.md) for migration, retirement, restore, and attempt states. A PASS remains evidence about the named selection and artifact/configuration; the fixed host runner implements observed provider activation and recovery.

No Pact Broker, hosted publishing, cloud service, or package publication is used. Future consumer additions require extending the fixed reference verifier's required selection and tests, registering the new immutable build/contract, and updating the runner manifest. Do not regenerate old consumers to make a broken provider pass.

For the current complete workflow use `./scripts/verify.sh` or the persistent [demo](demo.md). Version-specific consumer tests emit `target/pacts-v1` and `target/pacts-v2`; legacy files remain in `target/pacts`. The managed-release configuration hash covers behavior mode, route profile, exact routing manifest, and disabled fault controls. Frozen client artifacts and Pact files share a build inventory hash. Full manifest/epoch-bound admission and the current pinned selection are required for release eligibility.
