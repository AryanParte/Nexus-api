# Nexus project state

Last updated: November 29, 2026, America/New_York.

Status: **The eleven-phase local MVP and final portfolio-readiness pass are complete.** Final rerun `20261129T210045Z-96d9c8` passed 125 automated tests, 25 browser checks, deterministic SDK generation, real release activation/failure/recovery, coexistence, migration, monitoring, stale-decision rejection, and control-plane outage traffic. Cleanup passed and no disposable project resources remain. The persistent demo on port 9180 remains healthy with both version routes and no pending attempt. Main Nexus on 9080 and unrelated Docker projects were preserved.

## Objective and authorization

Build a focused local portfolio MVP demonstrating platform services, API lifecycle/versioning, compatibility, downstream protection, observability, resilience, developer tooling, and Java engineering. Nexus is a Spring Boot control plane with a fixed Orders provider and two real consumer examples; it is not a commercial gateway or general deployment platform.

- Phases 1–11 are authorized and complete. Phase 11 final acceptance/documentation includes an authorized local commit.
- The original no-Git restriction was superseded by the user's explicit Phase 8 commit/push request to https://github.com/AryanParte/Nexus-api.
- The final portfolio-readiness request authorizes the remaining presentation/evidence work. The user explicitly clarified **commit and push completed changes to AryanParte/Nexus-api**, superseding the conflicting no-Git paragraph in that request.
- Never commit private `.env`, credentials, caches, generated builds, or raw `work/` files. A short product demonstration guide and evidence-backed resume accomplishments are now authorized; broader interview preparation remains outside scope.
- Preserve unrelated Docker projects, including `relay-local`. Acceptance uses isolated project names and removes only owned resources.

## Read first

1. `PORTFOLIO_RESULTS.md` and `PORTFOLIO_EVIDENCE.json` for the latest full rerun, counting rules, measurements, and final handoff. `PHASE11_REPORT.md` and earlier artifacts preserve historical phase execution.
2. `../docs/quick-demo.md` for the short presentation, `../docs/accomplishments.md` for source-backed resume bullets, and `../docs/demo.md` for executable commands, failure exits, recovery, and reset; `../docs/migration.md` for the reference schema/client transition.
3. `ARCHITECTURE.md`, `ROADMAP.md`, and `DEMO_ACCEPTANCE.md` for invariants, completed roadmap, and final executable acceptance mapping.
4. `../docs/releases.md`, `../docs/contracts.md`, `../docs/sdk.md`, and `../api/nexus.openapi.json` for policy and developer contracts.
5. `NEXUS_PROPOSAL.md` and `RESEARCH.md` for approved scope and primary sources. Phase reports preserve historical evidence.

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
| Monitoring | Micrometer/Prometheus/Grafana and structured correlation logs implemented; bounded traffic and outage checks; tracing deferred |
| UI | React/TypeScript/Vite; production static UI served by Nexus; functional registry, compatibility, consumer, and release evidence views plus live health overview |
| Local runtime | Dedicated release demo 9180/18082/3002/9092; base app loopback 9080; PostgreSQL internal; optional Grafana 3001, Prometheus 9091 in this workspace (default 9090), sandbox 18081; host DB 15433/Vite 5173 |
| Security | Fixed-length bounded mutations, explicit header/media/exact-origin checks; runner token for privileged operations; no user accounts/public hosting |

Do not import Boot dependency management into the standalone Pact/SDK modules. Backend uses Flyway 12.4.0, PostgreSQL JDBC 42.7.14, JUnit 6.0.3, and Testcontainers 2.0.5. Frontend uses Node 24.22.3, React 19.3.1, Vite 8.4.0, TypeScript 7.0.2, and Vitest 5.1.2. Browser acceptance uses Playwright 1.65.1/Chromium 159.0.8154.6. Pins and checksums live in the toolchain/build files.

## Progress ledger

| Work | State | Evidence |
| --- | --- | --- |
| Research, scope, design | Complete; approved through Phase 11 | Research/proposal/architecture documents and user green lights |
| 1 Integration proof | Complete | `PHASE1_REPORT.md`; run `20261129T004449Z-72ba89`, 41 passing tests and 20 command checks |
| 2 Local foundation | Complete | `PHASE2_REPORT.md`; run `20261129T010020Z-3de515`, 17 automated tests plus browser/Compose checks |
| 3 Registry | Complete | `PHASE3_REPORT.md`; run `20261129T010707Z-74c8c8`, 24 automated tests plus registry/Compose/browser checks |
| 4 Compatibility | Complete | `PHASE4_REPORT.md`; run `20261129T011511Z-f62733`, 60 automated tests plus real engine/persistence checks |
| 5 Consumers/Pact | Complete | `PHASE5_REPORT.md`; run `20261129T012455Z-22edb9`, 74 automated tests plus real Pact checks |
| 6 Release policy | Complete | `PHASE6_REPORT.md`; run `20261129T013904Z-1644c4`, 88 automated tests plus real gate/Compose/browser checks |
| 7 Management SDK | Complete | `PHASE7_REPORT.md`; run `20261129T014546Z-e298fe`, 94 automated tests, 56 deterministic generated files, real standalone SDK example |
| 8 Functional interface | Complete | `PHASE8_REPORT.md`; run `20261129T020725Z-209b45`, 103 automated tests, 18 browser checks, functional desktop/mobile workflows |
| 9 Monitoring | Complete | `PHASE9_REPORT.md`; run `20261129T023857Z-200bfb`, 111 automated tests, 21 browser checks, exact traffic counters, outage/recovery, measured workloads |
| 10 Automated release demonstration | Complete | `PHASE10_REPORT.md`; run `20261129T031137Z-aef069`, 125 automated tests, 25 browser checks, observed activation/recovery and real migration |
| 11 Final acceptance/docs | Complete | `PHASE11_REPORT.md`; run `20261129T202651Z-aaece5`, one clean full pass: 125 automated tests, 25 browser checks, 16 real release checks, final documentation and scoped cleanup |
| Final portfolio handoff | Complete | `PORTFOLIO_RESULTS.md`; rerun `20261129T210045Z-96d9c8`, all 125 tests / 25 browser checks passed; short demo, quantitative evidence, and resume accomplishments |

## Current implementation and evidence

The current full verifier exited PASS against 182 unchanged inventoried executable/build/configuration files, including the manual CI configuration. It uses a fresh Compose/database volume and checks repeated seed/scenario behavior plus durable recreation. The first Phase 11 attempt had an incorrect test assumption: creating an unbound consumer identity does not advance the policy epoch. The check now edits API metadata, asserts the epoch increased, and observes STALE_DECISION before reservation. Production release policy was unchanged. The failed attempt is retained in the Phase 11 evidence history; Phase 10's prior combined verification remains historical.

Root modules: backend, examples/consumers, examples/orders-provider, sdk/java, and examples/sdk-usage. Flyway migrations V1–V5 are applied; future schema changes must use V6 or later. Canonical management OpenAPI is `api/nexus.openapi.json`; do not introduce a competing YAML source. Phases 10 and 11 do not change the database or management API payloads.

The 125 automated tests comprise backend 73, SDK 6, consumer/selection 11, provider 6, frontend 12, and local helpers 17. The 25 browser checks comprise health 7, management workflows 11, monitoring 3, and release/migration 4. All 57 generated Java SDK source files match three clean generations and the compiled inventory. Raw acceptance logs are under `work/evidence/phase11/20261129T210045Z-96d9c8/`; latest public evidence is `PORTFOLIO_EVIDENCE.json`; the nine earlier Phase 11 screenshots remain accurate captures of unchanged application screens. The acceptance provider was removed during whole-stack teardown and is explicitly historical evidence.

The persistent `nexus-demo` installation is separate: app 9180, active provider 18082, Grafana 3002, Prometheus 9092, internal PostgreSQL. It passed failed-first-deployment recovery by confirming absence, the normal CLI scenario, repeated seed with unchanged epoch, repeated scenario with unchanged active container, and 60 measured requests per version. The old invoice binding is RETIRED; new invoice v2 and fulfillment v1 are ACTIVE. Both version lines remain ACTIVE. Those original run results and exact image/configuration/manifests are recorded in Phase 10 evidence. The final portfolio pass separately repeated the completed scenario, ran an 80-request client workload, verified all four live provider dashboard queries, and confirmed the current runtime with no pending intent or reservation.

`scripts/release_runner.py` holds the fixed protocol implementation; `scripts/demo.py` provides commands. It builds once per seed, freezes consumer binaries/dependencies/Pacts, and verifies source/artifact hashes before new checks. Candidate modes are v1, unsafe, and coexist only. The provider disables undeclared/legacy routes and demo delay/error controls for managed releases. The declared manifest is checked against Docker configuration and HTTP routing metadata; selected Pact interactions exercise the actual candidate.

The runner selects every published baseline and current ACTIVE/MIGRATING pinned contract, checks exact native Pact coverage, admits evidence only at an unchanged epoch, obtains a decision, persists intent before claim, begins a fenced attempt, and observes real runtime state before completion. A BLOCK preserves the active container. Atomic state files and a file lock support fresh-process recovery. No Docker socket is mounted into Nexus.

Interrupted or unhealthy activation keeps the reservation. Recovery restores the exact prior artifact or confirms absence after a failed first deployment. A lost success acknowledgement reads the terminal attempt and validates active identity before clearing local intent; it never blindly rolls back. Unknown Docker state and ownership mismatch fail closed. There is no force-unlock or automatic expiry.

The actual CLI scenario retains v1, adds v2, executes InvoiceV2Client with BigDecimal money, and retires the old invoice binding only after actual target traffic plus backend checks. Fulfillment stays on v1. A v1-only restore is blocked because v2 remains supported. A coexistence restore reruns current evidence, including the reduced v1 consumer selection. Retired pins are displayed as historical evidence in the UI.

Phase 9 Micrometer/Prometheus/Grafana instrumentation remains intact. The main optional sandbox (`orders-monitor`, port 18081) is separate from the demo's `orders-active`. Its controlled error/latency workload is documented in `../docs/monitoring.md`; Phase 10 uses real clients against the active provider. Percentage axes are bounded to 0–100%. Request share is measured traffic, not unique-consumer adoption. Counters reset on provider replacement; release history stays durable in PostgreSQL.

The functional React UI handles registry uploads, reports, consumer pins/migration start, release evidence and journals, and Grafana links. It has no runner credential. State changes use optimistic revisions; stale decisions remain visibly historical. The generated SDK is independently managed, fixed-length, deadline-bounded, credential-scoped, redirect-disabled, and tested over real HTTP. Generated sources remain under target only.

## Reproduce

```sh
python3 scripts/bootstrap-local.py
./scripts/verify.sh
./scripts/demo.sh up
./scripts/demo.sh seed
./scripts/demo.sh scenario
./scripts/demo.sh status
```

Use scripts/mvn-local.sh and npm-local.sh to preserve workspace-local toolchains/caches. The full verifier uses `nexus-check-p11-*` resources and cleans only its own containers/volumes. Demo commands store private credentials/ownership/intent under ignored work/demo. Preserve that directory with its database. An explicit reset discards this demo only: `./scripts/demo.sh reset --confirm-reset nexus-demo`.

Main `nexus-local` remains on 9080 with the Phase 9 installation/data; its configured Prometheus port is 9091 because Relay uses 9090. `dev.sh down` preserves the main database. `demo.sh up` preserves demo state and the independently managed active provider. New source changes in reference modules require reset/reseed after resolving pending recovery; recovery itself can still use stored images/descriptors.

## Limits and next action

Full host acceptance is macOS ARM64. The final small comparison workload measured p50 97.9 ms, p95 230.3 ms, and max 282.9 ms across 20 warm requests without errors, below the provisional two-second p95 target. Only 2 Docker working-set samples were captured; these are not process-lifetime peaks. See `PORTFOLIO_RESULTS.md` for current observations and `../docs/performance.md` for methodology and preceding Phase 11 results. The manual CI file is locally syntax-checked but has not run remotely. Original-project redistribution licensing remains an owner decision. The original engine binaries were separately checked on ARM64/AMD64; broader full-stack portability remains unverified. Unknown-length/chunked mutations and unsupported OpenAPI constructs fail explicitly. Structural validation retains its documented self-comparison cost; measured small workloads are not capacity claims.

The single global registry epoch/freeze is conservative. Required contract pins cannot be overwritten in place; generic same-line promotion is deferred. Limits include 20 surfaces and 100 baselines/protected bindings per line. Retired lines cannot be resurrected. No arbitrary provider runner, gateway, distributed scheduler, automatic lease expiry, public authentication, or signed provenance is claimed. The fixed-port provider replacement has downtime.

Runner credentials and local Docker/database owners remain trusted. Nexus validates authenticated evidence consistency, not independent proof of execution. The routing manifest is declarative for fixed implemented profiles; selected Pact coverage is not exhaustive API behavior proof.

No mandatory MVP implementation work remains. The final portfolio-readiness pass passed full acceptance and completed the short demo guide, quantitative evidence, and resume accomplishments. Committing and pushing this completed snapshot is explicitly authorized; no remote CI execution is claimed. For future changes, choose an explicit scope, run the canonical verifier, and update this state. Optional cross-platform host support, more precise consumer attribution, generic runner integrations, tracing, and stronger provenance remain deferred. Keep future work within an explicitly requested scope; publication for this completed pass is authorized.
