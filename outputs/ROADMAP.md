# Nexus implementation roadmap

All eleven phases are complete. Phase 11 run `20261129T202651Z-aaece5` passed final acceptance; see [the report](PHASE11_REPORT.md). The numbered scopes below preserve the approved sequence and original exit criteria. [Project state](PROJECT_STATE.md) and the phase reports carry current evidence. The user authorized the initial Phase 8 commit/push and later local commits; the current Phase 11 authorization includes a local commit, with no new push.

There are eleven chunks. A chunk may span several sessions; completion means its exit conditions are observed, not merely that files exist. Do not begin a dependent chunk while its prerequisite remains uncertain. Effort estimates should be revised after the initial integration spike rather than treating this research as a delivery-time guarantee.

The final portfolio-readiness pass also completed: [current results](PORTFOLIO_RESULTS.md), [short demo guide](../docs/quick-demo.md), and [resume accomplishments](../docs/accomplishments.md). No additional implementation phase was required. The user explicitly clarified authorization to commit and push the completed snapshot.

## Dependency map

```mermaid
flowchart LR
    C1[1 Integration proof] --> C2[2 Foundation]
    C2 --> C3[3 Registry]
    C3 --> C4[4 Compatibility]
    C3 --> C5[5 Consumers and Pact]
    C4 --> C6[6 Release policy]
    C5 --> C6
    C6 --> C7[7 SDK]
    C6 --> C8[8 Interface]
    C5 --> C9[9 Monitoring]
    C6 --> C10[10 Release demo]
    C9 --> C10
    C7 --> C11[11 Acceptance and docs]
    C8 --> C11
    C10 --> C11
```

Chunks 4/5 and later 7/8/9 have useful parallelism after their API boundaries are stable. Keep shared dependency changes under one owner. Prefer getting the blocked-release path working before polishing the UI.

## Chunk 1 Prove the critical integrations

Status: complete. The final combined verification passed; exact pins and observed outcomes are in `PHASE1_REPORT.md`. The scope below is retained as the original exit specification.

**Purpose:** establish that the selected toolchain works together before committing to the application architecture.

Build a disposable local vertical spike with Java 25 and the selected supported Boot patch, PostgreSQL connectivity, pinned oasdiff, a standalone stable Pact/JUnit verifier, and a generated Java native client. Keep Boot dependency management in backend/provider modules and the tested Pact/JUnit 5 set in standalone modules, so Boot's JUnit 6 management cannot leak into them. Resolve JSON dependencies explicitly.

Run representative specification fixtures: unchanged, optional addition, removed operation, required response removal, newly required query parameter, request/response enum changes, local reference resolution, invalid OpenAPI, and blocked external references. Prove the deprecation normalization preserves supported guarantees, does not rewrite payload properties, and rejects sunset/stability bypasses. Test engine output/failure handling on the intended host architecture. Run a real consumer Pact test and provider verification over HTTP. Compile and call the generated client.

**Exit:** a reproducible pass/fail transcript, exact version/checksum inventory, selected generator options, and documented compatibility policy. Java 21 is the fallback if stable Pact fails on 25; OpenAPITools openapi-diff is the fallback if oasdiff packaging fails. Do not silently replace Pact with custom checks or support both engines. Record any substantive change to the proposal.

**Documentation:** dependency matrix, supported OpenAPI profile, ADR updates, and known limitations. Spike code becomes either useful fixtures/modules or is removed before completion.

## Chunk 2 Establish the local foundation

Status: complete. The main application and production UI run locally with PostgreSQL/Flyway, truthful health, bounded local mutation controls, and durable data. Backend/frontend/launcher tests and production/dev-proxy browser checks passed. Real container recreation and database outage/recovery passed. See `PHASE2_REPORT.md` for evidence and limits.

**Depends on:** 1.

Create the Maven module layout, backend application, PostgreSQL/Flyway configuration, structured error handling, health endpoint, test configuration, and Compose foundation. Establish the frontend development shell and production static-serving arrangement. Introduce same-origin mutation protections, bounded configuration, and consistent local port conventions early.

**Exit:** a documented local command starts the application and database; health/readiness work; a PostgreSQL Testcontainers test exercises a migration; restarting preserves data; invalid configuration fails clearly. No database port needs public exposure.

**Documentation:** prerequisites, environment-variable example, development loop, reset boundaries, and troubleshooting notes.

## Chunk 3 Implement registry and immutable versions

Status: complete. Registry/immutable revisions/consumer bindings and management OpenAPI are implemented and verified. Lifecycle metadata is persisted, but publication/retirement and completed migration stay reserved for the gated workflow; current consumer bindings conservatively cover the whole line. See `PHASE3_REPORT.md`.

**Depends on:** 2.

Finalize the management OpenAPI resource shapes. Implement API registration, lines, immutable specification revisions, hashing, lifecycle metadata, bounded listing, consumer identities, and binding metadata. All published revisions remain supported baselines until their line is retired; no baseline editor is needed. Validate uploads before accepting them. Add database uniqueness and referential constraints plus optimistic revisions.

**Exit:** create an Orders API and v1 revision through HTTP, retrieve exact stored content, reject malformed/unsupported input, prevent conflicting mutation of immutable content, and preserve history across restart. Test duplicate submissions, validation errors, and conflicting revisions using PostgreSQL.

**Documentation:** management API reference, lifecycle rules, and example requests.

## Chunk 4 Deliver compatibility analysis and reports

Status: complete. Immutable pairwise reports, native output, policy/input identities, deterministic guidance, and protected-consumer snapshots are implemented and verified. Structural decisions remain separate from release authorization. See `PHASE4_REPORT.md`.

**Depends on:** 3.

Integrate the bounded oasdiff adapter and normalization. Persist analyses and native findings, map potential consumer impact, add deterministic advice for common rules, and provide report retrieval/JSON download. Keep structural compatibility separate from contract verification and deployment status.

**Exit:** a real uploaded baseline/candidate pair yields correct breaking and informational findings with operation locations. Timeout, crash, invalid output, unsupported schema, and external-reference attempts cannot produce a pass. Repeating the same inputs/policy gives stable normalized findings. All unsupported-profile fixtures fail explicitly.

**Documentation:** policy semantics, engine fixture results, report fields, and migration-template limitations.

**Milestone A:** a useful registry and compatibility-report backend exists.

## Chunk 5 Add real consumers and Pact evidence

Status: complete. Real consumers generate local Pact V3 files; immutable registration, standalone HTTP verification, exact artifact/configuration and contract evidence, positive/negative demonstrations, and fail-closed selection checks are verified. Evidence remains a trusted-local-runner attestation, never release authorization. See `PHASE5_REPORT.md`.

**Depends on:** 3; can overlap 4.

Create the deterministic Orders reference provider plus invoice and fulfillment Java consumers. Their tests generate local Pact files by exercising actual consumer client/domain behavior. Implement immutable contract registration and a standalone HTTP verification runner. Record contract hashes, provider identity, exact selected contracts, nonzero interaction counts, and verifier results.

**Exit:** baseline v1 passes both consumers; the removed-money-field candidate fails invoice verification while fulfillment's selected interactions pass. A separate unchanged-spec/wrong-runtime-type candidate fails Pact despite a clean structural diff. Missing or empty contract selection is an error. Provider-state setup is local/demo-only.

**Documentation:** adding a consumer, running verification, expected findings, and consumer protection limits.

## Chunk 6 Enforce evidence and release policy

Status: complete. Immutable evidence-bound decisions, explicit contract pins, authenticated runner evidence, all published baselines, fenced reservations, lifecycle transitions, and durable recovery are verified. Final run `20261129T013904Z-1644c4` passed 88 automated tests plus real gate/Pact/Compose/browser checks. Automated provider activation remains Chunk 10. See `PHASE6_REPORT.md`.

**Depends on:** 4 and 5.

Implement the release evidence tuple, required-check selection, structured decisions, release-attempt journal, idempotency, baseline/registration revision checks, and the single local deployment reservation. Distinguish replacement, new line, migration, retirement, and restore policies.

**Exit:** a valid candidate receives allow; breaking, missing, stale, failed, zero-interaction, or errored evidence blocks. A changed spec, image, behavior configuration, consumer contract, supported baseline, normalization, or policy invalidates the prior decision. Migrating consumers retain all old-line checks until explicitly moved. A combined v1/v2 image cannot omit checks for retained v1. Concurrent activation claims cannot both succeed. A release failure does not mark a revision active.

**Documentation:** decision table, trust boundary, deployment state transitions, recovery contract, and reason codes.

**Milestone B:** the backend can explain and reject an unsafe release using real evidence.

## Chunk 7 Provide the Java management SDK

Status: complete. The independently managed Java/native SDK compiles, three clean generations produce 56 byte-identical Java files matching the compiled build, and a standalone consumer calls real management endpoints and handles BLOCK plus HTTP errors. Final run `20261129T014546Z-e298fe` passed 94 automated tests and real SDK/Pact/Compose/browser acceptance. See `PHASE7_REPORT.md` and `../docs/sdk.md`.

**Depends on:** 6 for a stable management API.

Generate one Java client with a pinned OpenAPI Generator setup. Supply a short handwritten example that registers a revision, requests analysis, and prints its decision/report. Keep generated code isolated and provide a deterministic regeneration/check command using ordinary file comparison, without requiring Git.

**Exit:** generation is reproducible, the client compiles, and the example successfully calls the running platform. Exercise a blocked/invalid request and document how errors are represented. Demonstrate that the client is reusable outside the backend module.

**Documentation:** SDK quickstart, generation command/options, artifact layout, and local usage. No package-registry publication.

## Chunk 8 Build the functional interface

**Status: complete.** Final run `20261129T020725Z-209b45` passed 103 automated tests and 18 browser checks. See `PHASE8_REPORT.md`, `PHASE8_EVIDENCE.json`, and `../docs/interface.md` for implemented workflows, screenshots, boundaries, and reproduction.

**Depends on:** 6; can overlap 7/9.

Build the registry/detail, comparison, consumer, and release views described in the architecture. Support spec uploads, baseline/candidate selection, potential-impact and verification categories, lifecycle actions, migration guidance, JSON report export, and release evidence inspection. Add the Grafana link when monitoring is available.

**Exit:** a user can register specifications and inspect a blocked release without database access or raw JSON. Loading, empty, invalid-input, unavailable-backend, and stale-evidence states are clear. Keyboard controls work. A focused browser test covers upload/compare/report and blocked-release inspection.

**Documentation:** short UI walkthrough and screenshots captured from functioning screens. Do not create mock charts presented as real metrics.

## Chunk 9 Add observability and bounded performance checks

**Status: complete.** Final run `20261129T023857Z-200bfb` passed 111 automated tests and 21 browser checks. See `PHASE9_REPORT.md`, `PHASE9_EVIDENCE.json`, `PHASE9_MEASUREMENTS.json`, and `../docs/monitoring.md` for real workload, dashboard, outage/recovery, and limitations.

**Depends on:** 5 and the foundation; can overlap 7/8.

Instrument management and provider HTTP requests, diff duration/outcomes, and release decisions. Provision Prometheus and Grafana with a small dashboard. Add deterministic consumer traffic with a controlled error/latency scenario. Use bounded labels and structured correlation logs.

**Exit:** live requests for both lines appear in request-rate, error-rate, p95, and version-share panels. A no-traffic state is accurate. Stopping metrics components does not break API calls. A small measured workload reports hardware, workload, latency, and error rate; investigate observed bottlenecks before optimizing.

**Documentation:** metric definitions, dashboard guide, scrape window/delay, measured results, and cardinality constraints.

## Chunk 10 Automate the gated release and coexistence scenario

**Status:** Complete with combined full-run and focused browser evidence; the final journal timing check was rerun after correction. See `PHASE10_REPORT.md` for the exact history. See `../docs/demo.md` and `../docs/migration.md`.

**Depends on:** 6 and 9.

Complete the local release runner using fixed known build/deployment targets. Build once, test an isolated candidate, obtain/revalidate the gate, reserve the attempt, activate the exact image/configuration, check actual health/manifest, and journal the outcome. Preserve the previous artifact and provide explicit recovery and gated restore instructions.

Add repeatable seed, scenario, migration, status, and reset commands. The candidate for the initial failure replaces the v1 surface; the successful new-major artifact retains v1 and adds v2. Move the adapted invoice consumer to v2 while fulfillment stays on v1.

**Exit:** the provided workflow refuses the unsafe candidate and leaves active v1 untouched; the coexistence candidate passes checks for both surfaces; actual consumer traffic demonstrates migration. Simulated interruption/deployment failure yields truthful state and recoverable instructions. No Docker socket is mounted into Nexus.

**Documentation:** complete demo runbook, migration guide, expected command outcomes, downtime limitation, and recovery procedure.

## Chunk 11 Finish acceptance and publication-ready documentation

**Status:** Complete. One stable-source full run passed 125 automated tests, 25 browser checks, real release/migration/recovery/outage acceptance, and scoped cleanup. README, architecture, developer guides, notices, manual CI configuration, measurements, and handoff state are complete. See `PHASE11_REPORT.md`.

**Depends on:** 7, 8, and 10.

Run the complete acceptance suite from a clean local data directory, repeat it without duplicate-seed failures, and verify state preservation after ordinary restarts. Check that all user-visible claims match the implemented behavior. Fix discovered reliability and usability defects before adding features.

Produce the professional repository README, architecture diagram, supported-feature matrix, API/SDK guide, testing commands, migration walkthrough, monitoring screenshots, limitations, third-party notices. Add a CI configuration that invokes the same local validation commands when the user eventually publishes; no remote execution or publication occurs now.

**Exit:** every mandatory acceptance condition in `DEMO_ACCEPTANCE.md` has observed evidence; no misleading placeholder results; no secrets or unnecessary generated build artifacts; project state identifies remaining optional work. The existing repository is ready for the authorized local commit; any later push and selection of a project redistribution license remain owner-controlled.

## Implemented source layout

```text
nexus/
  README.md
  THIRD_PARTY_NOTICES.md
  pom.xml
  backend/                         Control plane and PostgreSQL integration tests
  web/                             Functional React interface
  sdk/java/                        Generated SDK build and transport helpers
  examples/sdk-usage/              Independent SDK consumer
  examples/orders-provider/        Fixed reference provider
  examples/consumers/              Actual clients, generated Pacts, verifier
  tests/browser/                   Chromium acceptance workflows
  tests/local/                     Local tool/runner configuration checks
  api/nexus.openapi.json           Canonical management API
  api/examples/                    Versioned example specifications
  infra/                          Docker, Compose, Prometheus, Grafana
  scripts/                        Bootstrap, demo, recovery, verify.sh
  docs/                           Development, API/SDK, migration, demo guides
  outputs/ARCHITECTURE.md          Implemented design and decisions
  outputs/PROJECT_STATE.md         Single current handoff state
  outputs/DEMO_ACCEPTANCE.md       Final executable acceptance mapping
  outputs/PHASE*_REPORT.md         Historical scope and observed results
  .github/workflows/ci.yml         Manual trusted-runner verification
  .gitignore
```

Compatibility fixtures live with backend tests; contract verification lives with the consumer module. Generated Java sources, Pacts, builds, caches, credentials, and raw execution artifacts stay under ignored target/work directories. The historical spike remains under `spikes/` as research evidence, outside the production root build. Planning and phase artifacts remain under `outputs/`.

## Session completion rule

At the end of each implementation session, record the chunk status, changed paths, exact checks and results, unresolved failures, deviations, and next runnable action. Mark partial work as partial. Update the API/architecture documentation whenever behavior changes. Do not present proposed tests as executed or unfinished chunks as completed.
