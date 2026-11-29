# Nexus Phase 6 — release policy and recovery

Phase 6 is complete. Nexus now evaluates complete provider manifests against supported API baselines and required consumer contracts, protects deployment with a single fenced reservation, and records durable activation/recovery state. The user-facing release editor and automated Docker activation remain later phases.

## Delivered

- Flyway V5 adds immutable decisions, authenticated-runner evidence markers, required contract pins, published revision history, a single deployment slot, and an append-only transition journal.
- An ALLOW decision binds the exact image ID, behavior configuration, complete line/spec manifest, baseline/candidate hashes, contract/build identities, binding revisions, evidence IDs, and engine/verifier/policy versions.
- Every published revision remains a structural baseline. Every ACTIVE/MIGRATING consumer binding remains protected. A retained supported line cannot disappear from a combined manifest without explicit, eligible retirement.
- Explicit initial required-contract selection prevents a newer upload from silently replacing an established expectation. Public verification attestations cannot authorize releases; a private local runner credential is required for manifest-bound evidence and deployment transitions.
- Stale registration or policy invalidates decisions. Claims allocate increasing fences; competing claims cannot both own the single deployment slot. Registry writes freeze during activation/recovery.
- Exact retries are idempotent. Failed or uncertain activation does not publish a revision and retains the reservation until explicit recovery confirms the previous active deployment, or absence after a failed first deployment.
- Deprecation preserves support. Migration completion requires a verified target for the same consumer/API in the confirmed active deployment. Retirement requires no remaining protected consumers. Restore requires a previously successful exact artifact plus fresh current checks.
- The management OpenAPI contract, local runner, reproducible acceptance command, credential handling, and developer documentation are updated.

## Observed results

Final combined run **`20261129T013904Z-1644c4` passed**. [PHASE6_EVIDENCE.json](PHASE6_EVIDENCE.json) preserves the exact image, source hashes, native Pact results, browser checks, and local upgrade checks. Source inventory was unchanged throughout the final run and rechecked before upgrading the workspace.

**88 automated tests passed**, with no backend/example failures, errors, or skips:

- 70 backend tests, including 13 PostgreSQL-backed release-policy tests.
- Seven independently managed consumer/selection tests and two provider tests.
- Four frontend tests and five launcher tests, including private credential persistence.

Additional acceptance includes semantic OpenAPI validation, seven browser checks, real Pact HTTP runs, exclusive claim/cancel, persisted decisions across container recreation, and PostgreSQL outage/recovery.

| Real provider mode | v1 comparison | Pact result | Release decision |
| --- | --- | --- | --- |
| normal | ALLOW | Both consumers pass | ALLOW |
| removed-money | BLOCK | Invoice fails; fulfillment passes | BLOCK |
| wrong-type with unchanged specification | ALLOW | Invoice fails; fulfillment passes | BLOCK |

The real Pact scenario evaluates draft manifests and deliberately ends the successful reservation with CANCELLED: those temporary provider containers are removed. It does not claim a disposable candidate became active. Published-baseline replacement, coexistence, migration, retirement, restore, and failed/interrupted activation are exercised separately through database integration tests with synthetic trusted observations. The distinction is preserved in the evidence and documentation.

The negative Pact outcomes must contain the expected money-field mismatch and complete interaction counts; an unrelated verifier failure cannot satisfy acceptance. The final real run rejects missing/empty selections and confirms that failed runtime behavior cannot be hidden behind structural ALLOW. [Sample release decisions](PHASE6_SAMPLE_DECISIONS.json) contain the actual positive and negative results.

## Run and inspect

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase6.sh
./scripts/dev.sh up
```

The workspace application runs at **http://localhost:9080**, upgraded using the final verified image. Migration V5 is applied, the existing installation identity and database volume are preserved, and no database reset occurred. The current UI remains the live connection dashboard; release functionality is available through the management API and automated verification.

[Release policy and recovery](../docs/releases.md) documents the decision table, API payloads, state transitions, idempotency, reason codes, recovery, and trust boundary. [Development instructions](../docs/development.md) cover local configuration. Raw logs and screenshots are under `work/evidence/phase6/20261129T013904Z-1644c4/`. An earlier exploratory passing run is retained but is not the final source/verification claim.

The acceptance command cleans only its disposable Nexus/Pact resources. Unrelated Docker projects are untouched. The main Nexus stack and local built images remain available.

## Deliberate limits and next work

The runner token establishes a trusted local caller; it does not cryptographically prove Pact execution or runtime health. Nexus has no Docker socket. The Phase 10 runner must inspect the actual container and supply truthful activation/recovery observations. There is no automatic lease expiry or force-release bypass.

The global registry epoch and freeze are deliberately conservative, including unrelated draft changes. Input/history limits fail closed. Required contracts cannot be replaced in place; generic same-line consumer-build promotion is deferred. Retirement is permanent in this MVP. Deprecation notice/target metadata is deferred. The fixed real verifier supports the two reference Orders consumers. Full cross-platform acceptance and performance measurement remain future work.

Phase 7 is the generated Java management SDK and a real usage example, with deterministic regeneration and HTTP error handling. It has not begun. Monitoring, release UI, and complete automated coexistence remain their scheduled phases.

Interview walkthrough preparation is excluded. No Git operations or remote publication occurred.
