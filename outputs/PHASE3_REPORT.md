# Nexus Phase 3 — registry and immutable versions

Phase 3 implements the registry management API on the existing local Spring Boot/PostgreSQL application. API identities, version lines, immutable OpenAPI revisions, consumers, and consumer-to-line bindings are persisted through Flyway V2. The current UI remains a connection overview and accurately identifies the registry API as available; the registry editor is a later phase.

## Implemented behavior

- Register/list/read APIs and version lines; update API description/owner with optimistic revision checks.
- Upload restricted OpenAPI 3.0.3/3.0.4 JSON or YAML through a bounded JSON wrapper. Reuse the Phase 1 parser/profile and pinned oasdiff 1.41.0 for semantic validation. Invalid, unsupported, unavailable, or busy validation cannot create a revision.
- Store original UTF-8 bytes and SHA-256, retrieve exact content, and list immutable version history. Identical retries return the existing ID; conflicting labels or content aliases return 409.
- Enforce immutable revisions in PostgreSQL, together with unique identities and foreign keys. Couple mutations with internal audit events in transactions.
- Register consumers and line bindings. Beginning migration preserves the old binding in MIGRATING state; stale updates fail.
- Provide the management OpenAPI contract at `api/nexus.openapi.json`, an Orders example, and a complete HTTP guide at `docs/registry.md`.

Publication, activation, retirement, and completed consumer migration remain reserved for the later release/contract workflow. Registering a document is not a release authorization. Current bindings conservatively cover the whole line; contracts, consumer builds, exact expected revisions, and operation subsets arrive in later phases.

## Verification

Final combined run: `20261129T010707Z-74c8c8`.

| Check | Result |
| --- | --- |
| Backend | 16 passing tests, no failures/errors/skips |
| Frontend | 4 passing tests and strict TypeScript/production build |
| Local launcher | 4 passing regression tests |
| Chromium | 7 passing checks of the working production UI, mobile layout, refresh, error/retry, and request identity |
| Management contract | Pinned oasdiff semantic validation passed |
| Registry | Real HTTP registration, duplicate retry, byte/hash retrieval and PostgreSQL constraints |
| Invalid uploads | Malformed syntax, unsupported dialect, semantically invalid OpenAPI, and external references rejected |
| Concurrency | Two updates using one expected revision produced exactly one 200 and one 409 |
| Missing validator | Valid input failed closed with 503 VALIDATOR_UNAVAILABLE |
| Persistence | Exact specification survived application restart and Docker container recreation with the database volume retained |
| Failure/recovery | Database outage removed readiness; liveness stayed healthy; restarting the database restored service |
| Isolation | Disposable test project cleaned; unrelated Docker projects untouched |

There are **24 automated tests**, plus the browser and Compose acceptance checks. Phase 1's separate 41-test proof is retained as historical evidence, not counted as rerun. The promoted profile/adapter code differs from the verified spike only in its package declaration. The seven new registry tests execute the actual validator and database rather than substituting mocks.

The final machine-readable report is [PHASE3_EVIDENCE.json](PHASE3_EVIDENCE.json). Full logs, dependency tree, source hashes, and screenshots remain under `work/evidence/phase3/20261129T010707Z-74c8c8/`. Historical Phase 2 evidence remains unchanged; current source naturally supersedes its hashes.

## Reproduce and use

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase3.sh
./scripts/dev.sh up
```

The host bootstrap now includes the checksum-pinned oasdiff binary. Docker builds package the matching pinned Linux binary; no host engine is required for the Docker runtime. Full verification remains tested on macOS ARM64. The runtime stays at http://localhost:9080 with PostgreSQL internal to Compose.

Start with `docs/registry.md` for curl examples, request shapes, pagination, duplicate semantics, and error codes. The management API is under `/api/v1`; mutations retain the Nexus request-header, origin, media type, and fixed-length safeguards.

The running workspace was upgraded from V1 to V2 without resetting PostgreSQL. Its original installation ID is preserved and the running image matches the verified image.

[Current interface screenshot](PHASE3_UI.png)

## Decisions and limits

The promoted validator currently performs a self-comparison, preserving the established semantic-validation/process-failure checks at the cost of duplicate validation work. Validation runs outside the database transaction, with two available slots, subprocess deadlines, output limits, and temporary-file cleanup. Phase 4 can extract a dedicated validator without changing acceptance semantics.

List operations use bounded offset pagination and are not snapshot-consistent under concurrent inserts. The request envelope defaults to 1 MiB, including JSON escaping; individual specifications are independently capped at 1 MiB. Audit events are persisted internally, with no audit browser or authentication added. The Docker image tag retains its original local name; the evidence records its actual immutable image identity.

The next phase is compatibility analysis/report persistence and consumer-impact mapping. Phase 4 has not started. Interview walkthrough preparation remains excluded. No Git operations or remote publication were performed.
