# Nexus project state

Last updated: November 28, 2026, America/New_York.

Status: **Phase 8 is complete and verified.** Final run `20261129T020725Z-209b45` passed 103 automated tests, 18 browser checks, deterministic SDK generation, real HTTP SDK usage, real Pact release decisions, persistence, and database recovery. All 57 generated Java sources match across three clean generations and the compiled build. The local workspace serves the functional interface on schema V5 with its installation identity and registry data preserved. See `PHASE8_REPORT.md`, `PHASE8_EVIDENCE.json`, and `../docs/interface.md`. Phase 9 has not started.

## Objective and authorization

Build a focused local portfolio MVP demonstrating shared services, API lifecycle/versioning, backward compatibility, downstream protection, observability, resilience, testing/debugging, secure coding, SDKs, and migration documentation. The user targets an Oracle platform software engineering role and wants Java experience to complement Python/AI infrastructure work.

Nexus is a compatibility and release control plane with an Orders provider and two real consumer examples. It is not a commercial gateway or general deployment platform. Local operation without paid infrastructure is required.

- Phases 1–8 are authorized and complete. Await user approval before beginning Phase 9.
- After Phase 8 completion, the user explicitly authorized committing and pushing the current project to https://github.com/AryanParte/Nexus-api. This supersedes the original no-Git/no-publication restriction for that snapshot.
- Keep development local by default. Future publication and unrelated remote changes require applicable user authorization. Private `.env`, credentials, caches, generated builds, and raw `work/` artifacts remain excluded.
- Phase reports describe historical local-only verification before this publication request; their no-Git statements refer to those completed phases.
- Interview walkthrough preparation is excluded.
- Preserve unrelated Docker projects. Use uniquely scoped test projects and remove only their disposable resources.
- Keep credentials in private ignored `.env`; never print the database password or runner token.

## Read first

1. `PHASE8_REPORT.md` for current verified scope and limitations; `PHASE7_REPORT.md` for the SDK and `PHASE6_REPORT.md` for release policy.
2. `NEXUS_PROPOSAL.md` for overall MVP scope.
3. `ARCHITECTURE.md` for design invariants and the current Phase 8 boundary.
4. `ROADMAP.md` for dependencies and exit conditions.
5. `DEMO_ACCEPTANCE.md` for final product acceptance.
6. `RESEARCH.md` for primary sources and technology decisions.
7. `../docs/sdk.md`, `../docs/releases.md`, and `../api/nexus.openapi.json` for SDK usage and the concrete management API.

## Decisions to preserve

| Topic | Decision |
| --- | --- |
| Architecture | Spring MVC modular monolith control plane; independent stateless reference provider |
| Runtime | Temurin 25.0.5.1+2, Boot 4.1.3, PostgreSQL 17.12, Maven 3.9.11 |
| Compatibility | oasdiff 1.41.0 with restricted self-contained OpenAPI 3.0.3/3.0.4 profile; versioned normalization, fail-closed policy |
| Contracts | Pact JVM 4.6.15/JUnit 5.12.2, independent dependency management; immutable local V3 files |
| Releases | Exact image/configuration/full manifest; all published baselines and ACTIVE/MIGRATING bindings; one fenced deployment slot |
| Trust | Private credential admits local runner evidence/observations; public reports cannot authorize; no independent cryptographic execution proof |
| Freshness | Global registry epoch; conservative registry freeze during reservation, activation, and recovery |
| Lifecycle | Required contracts explicitly pinned; deprecation preserves checks; verified migration; zero protected bindings before retirement; restore re-evaluates current checks |
| Routing | Explicit v1/v2 paths; no gateway or implicit latest route |
| SDK | Working Java/native OpenAPI Generator 7.28.0 SDK; independent Jackson 2 dependencies, deterministic file comparison, no publication |
| Monitoring | Micrometer/Prometheus/Grafana and structured logs planned; tracing deferred |
| UI | React/TypeScript/Vite; production static UI served by Nexus; functional registry, compatibility, consumer, and release evidence views plus live health overview |
| Local runtime | Compose publishes only app loopback 9080; PostgreSQL internal; host development explicitly uses loopback DB 15433 and Vite 5173 |
| Security | Fixed-length bounded mutations, explicit header/media/exact-origin checks; runner token for privileged operations; no user accounts/public hosting |

Do not import Boot dependency management into the standalone Pact/SDK modules. Backend uses Flyway 12.4.0, PostgreSQL JDBC 42.7.14, JUnit 6.0.3, and Testcontainers 2.0.5. Frontend uses Node 24.22.3, React 19.3.1, Vite 8.4.0, TypeScript 7.0.2, and Vitest 5.1.2. Browser acceptance uses Playwright 1.65.1/Chromium 159.0.8154.6. Pins and checksums live in the toolchain/build files.

## Progress ledger

| Work | State | Evidence |
| --- | --- | --- |
| Research, scope, design | Complete; approved through Phase 8 | Research/proposal/architecture documents and user green lights |
| 1 Integration proof | Complete | `PHASE1_REPORT.md`; run `20261129T004449Z-72ba89`, 41 passing tests and 20 command checks |
| 2 Local foundation | Complete | `PHASE2_REPORT.md`; run `20261129T010020Z-3de515`, 17 automated tests plus browser/Compose checks |
| 3 Registry | Complete | `PHASE3_REPORT.md`; run `20261129T010707Z-74c8c8`, 24 automated tests plus registry/Compose/browser checks |
| 4 Compatibility | Complete | `PHASE4_REPORT.md`; run `20261129T011511Z-f62733`, 60 automated tests plus real engine/persistence checks |
| 5 Consumers/Pact | Complete | `PHASE5_REPORT.md`; run `20261129T012455Z-22edb9`, 74 automated tests plus real Pact checks |
| 6 Release policy | Complete | `PHASE6_REPORT.md`; run `20261129T013904Z-1644c4`, 88 automated tests plus real gate/Compose/browser checks |
| 7 Management SDK | Complete | `PHASE7_REPORT.md`; run `20261129T014546Z-e298fe`, 94 automated tests, 56 deterministic generated files, real standalone SDK example |
| 8 Functional interface | Complete | `PHASE8_REPORT.md`; run `20261129T020725Z-209b45`, 103 automated tests, 18 browser checks, functional desktop/mobile workflows |
| 9 Monitoring | Not started | Structured logs and health exist; no usage dashboard yet |
| 10 Automated release demonstration | Not started | Real Pact runner exists; activation runner/coexistence traffic remain |
| 11 Final acceptance/docs | Not started | Phase documentation exists; full final product acceptance remains |

## Implementation and evidence

Root modules are `backend`, `examples/consumers`, `examples/orders-provider`, `sdk/java`, and `examples/sdk-usage`. Phase 1 spikes remain independently reproducible and unchanged. The current management contract is JSON at `api/nexus.openapi.json`; do not create a conflicting YAML source.

Migrations V1–V5 are applied. Future schema changes must use V6 or later. V1 creates installation state, V2 registry/immutable specs, V3 analyses, V4 contracts/verifications, and V5 release policy/required pins/reservations/publication/journal. Do not modify applied migrations.

The 71 backend tests include 14 release integration tests and 30 promoted engine/profile tests. Six SDK transport tests, seven consumer/selection tests, two provider tests, twelve frontend tests, and five launcher tests bring the total to 103. The standalone Java usage example is an additional real HTTP acceptance check, not a JUnit test. Eighteen browser checks and real Pact/Compose checks are additional. Final evidence includes source hashes taken before and after the stable verification run.

Real normal provider behavior passes both consumers and yields ALLOW. Removed-money and unchanged-spec/wrong-type behavior fail invoice, pass fulfillment, and yield BLOCK. Structural ALLOW alone cannot authorize an unsafe runtime. A second release claim fails while the first holds the reservation; the successful real scenario cancels before removing its disposable provider containers.

Publication, coexistence, migration completion, retirement, restore, interrupted activation, and recovery use synthetic trusted observations in database-backed integration tests. Automated real active-provider inspection/replacement remains Phase 10. Never label a removed acceptance candidate as active.

Decisions and journal entries are immutable. Reports include the exact request and evidence tuple. Exact retries return stored/current state; changed payloads conflict. Only a healthy exact activation observation publishes revisions. Failed/interrupted activation retains its reservation across restart; explicit recovery confirms the prior active artifact or absence after a failed first deployment. Deprecation never removes consumer protection.

The Java SDK is generated from the canonical OpenAPI contract with five API groups. Maintained source lives in `sdk/java/pom.xml` and `sdk/java/src`; generated Java lives only under `target/generated-sdk`. A model-name mapping changes OpenAPI Consumer to Java RegisteredConsumer to avoid a standard-library import collision. Phase 8 adds bounded read-only decision/attempt history operations and a ReleaseSummary model without changing existing payloads. Small `NexusClients` helpers configure deadlines, preserve problem responses, and scope optional runner credentials to the original authority/runner path with redirects disabled.

`scripts/generate-sdk.py --check` compares three clean Java source inventories without Git; full acceptance confirms the clean compiled inventory matches. `examples/sdk-usage` depends only on the SDK, with no backend/Spring/Pact runtime jars. It creates draft registry data, checks exact upload/download behavior, prints a structural BLOCK and release BLOCK, verifies decision retry/readback, and handles real HTTP 400/403/404/409 responses. `scripts/sdk-example.sh` defaults to the main installation and therefore mutates its registry/epoch; use the full disposable verifier for isolated acceptance. Generated unknown enum sentinels are never interpreted as ALLOW or ACTIVE. There is no automatic mutation retry, runtime `.env` loading, or publication.

The functional interface lives in `web/src/App.tsx`, `Overview.tsx`, `Registry.tsx`, `Compare.tsx`, `Consumers.tsx`, `Releases.tsx`, `management.ts`, and `ui.tsx`. Bookmarkable hash routes support immutable uploads/downloads, comparisons and migration guidance, consumer expectations, Pact evidence, release decisions, and attempt journals. The UI submits ordinary management mutations only; no runner secret or deployment authority is available in browser code. Decisions show stale registry epochs without equating eligibility with activation. HTTP conflicts retain input, reads cancel obsolete requests, and unknown statuses never become positive outcomes.

`tests/browser/phase8.mjs` drives the actual production interface through upload, contract protection, migration start, comparison, report export, blocked-release history, stale evidence, concurrent edit conflict, real Pact failure inspection, keyboard navigation, mobile layout, and controlled error recovery. Native invalid-name checks and browser console checks guard the validation fix discovered during development. Screenshots and hashes are preserved in the Phase 8 evidence. Unsaved forms do not survive navigation; collections have bounded pagination, not transactional snapshots. No metrics are fabricated.

## Reproduction and limitations

With Docker running:

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase8.sh
./scripts/dev.sh up
```

Use `scripts/mvn-local.sh`, `scripts/npm-local.sh`, and the documented verifier to keep toolchains/caches in `work/`. The full verifier uses isolated `nexus-check-p8-*` and Pact containers, preserves logs under `work/evidence/phase8/<run>/`, and cleans only its disposable resources. `dev.sh down` preserves the main database. The existing `nexus-local` stack remains running at http://localhost:9080.

`dev.sh` adds a private random runner credential to old `.env` files while preserving existing database credentials. Backend runner endpoints are disabled without a configured credential of sufficient length. There is no browser runner token. No Docker socket is mounted in Nexus.

The runtime is verified on macOS ARM64. Engine binaries started on ARM64/AMD64 during Phase 1, but full cross-platform acceptance is pending. Unknown-length/chunked mutations are rejected. Unsupported specification constructs fail explicitly. Validation still uses self-comparison with known duplicate-work cost. Full performance/resource measurements are pending.

The global registry epoch/freeze is intentionally conservative. Established contract pins cannot be replaced in place; generic same-line build promotion is deferred. More than 100 historical baselines or protected bindings per line blocks; candidates have at most 20 surfaces. Retired lines cannot be resurrected. Deprecation notice/target metadata is deferred. The fixed real verifier supports invoice-worker and fulfillment-worker for OrdersProvider; expanding providers/consumers needs corresponding runner tests.

The backend validates evidence consistency and authenticated local caller identity, not actual external execution. A trusted local credential holder or database owner can bypass the intended workflow. No public deployment security, signed provenance, distributed scheduler, automatic lease expiry, or force-release override is claimed.

## Next action

On Phase 9 approval, implement observability and bounded performance checks from Chunk 9. Instrument management/provider HTTP requests, compatibility duration/outcomes, and release decisions with bounded metric labels. Provision local Prometheus/Grafana, deterministic consumer traffic, and a controlled error/latency scenario. Show real request rate, error rate, p95 latency, and version share with accurate no-traffic states. Confirm monitoring outages do not break API calls and record a measured bounded workload before considering optimization.

Add the Grafana link to the existing interface once the dashboard is functional. Preserve the publication authorization boundary above, independently managed SDK/Pact modules, and the distinction between policy tests and real provider activation. Automated active-provider inspection/replacement remains Phase 10. Interview walkthrough preparation remains excluded.
