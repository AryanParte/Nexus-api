# Nexus

**Evolve an API without silently breaking its consumers.**

Nexus is a local API lifecycle platform built with Java, Spring Boot, PostgreSQL, and React. It combines OpenAPI compatibility analysis with real consumer contracts, then gates deployment of a reference provider using the exact verified image, configuration, and served-version manifest.

The Orders example makes the problem concrete: removing a money field breaks invoice processing even though fulfillment still works. Nexus blocks that replacement, preserves the active provider, and lets invoice migrate to v2 while fulfillment continues using v1.

![Nexus explains a blocked release](outputs/phase11-screenshots/unsafe-release.png)

*Actual local demo data. Structural findings, Pact results, release eligibility, and observed activation are separate records.*

## Quickstart

For the complete release demo: **macOS ARM64**, Docker with Compose v2 running, and Python 3.11+ with tarfile data-filter support. First-time dependency, image, and browser downloads need internet access. No cloud account or paid service is required.

```sh
python3 scripts/bootstrap-local.py
./scripts/demo.sh up
./scripts/demo.sh seed
./scripts/demo.sh scenario
./scripts/demo.sh status
```

Open [Nexus](http://localhost:9180) and [Grafana](http://localhost:3002/d/nexus-overview/nexus). The provider serves [v1](http://localhost:18082/v1/orders/42) and [v2](http://localhost:18082/v2/orders/42) after the scenario succeeds. PostgreSQL stays internal. Generated private credentials and runner state stay in ignored `work/demo/`.

The seed and completed scenario can be repeated. To populate rate charts after an idle period:

```sh
./scripts/demo.sh traffic --invoice-version v2 --rounds 40
```

Use the [two-to-three-minute presentation guide](docs/quick-demo.md) to show prepared release evidence and live traffic. The [demo runbook](docs/demo.md) covers individual releases, expected nonzero exits, interrupted activation, recovery, port conflicts, and explicit reset. Keep runner state with its database. Provider replacement has a short downtime window.

For just the registry/UI, `./scripts/dev.sh up` builds everything inside Docker and serves [localhost:9080](http://localhost:9080), without a host Java/Node installation. That separate workspace has its own database and is not changed by the demo. Full host-runner acceptance is currently macOS ARM64; other operating systems are not claimed as verified.

## Reproducible engineering scenario

1. Register immutable v1 specs and pin generated invoice/fulfillment contracts.
2. Verify and activate v1, then run both actual Java clients.
3. Propose a v1 replacement that removes `totalCents`.
4. Observe structural BLOCK, invoice FAIL, fulfillment PASS, and conservative potential-impact reporting.
5. Refuse the unsafe release without changing the active v1 container.
6. Verify and activate a coexistence artifact that retains v1 and adds v2.
7. Run the adapted invoice client, complete its verified migration, and keep fulfillment protected on v1.
8. Inspect measured traffic, durable release journals, and refusal of a v1-only restore that would remove supported v2.

The complete acceptance suite also checks retirement protection, stale evidence, failed-first-deployment recovery, concurrency/fencing, outages, persistence, and behavior changes that the specification alone cannot detect. See the [acceptance matrix](outputs/DEMO_ACCEPTANCE.md).

## Supported scope

| Capability | Implementation and boundary |
| --- | --- |
| API registry | APIs, version lines, immutable specification bytes/hashes, lifecycle history, consumer bindings |
| Compatibility | Pinned oasdiff with a restricted self-contained OpenAPI 3.0.3/3.0.4 profile, native reports, deterministic advice; [semantics](docs/compatibility.md) |
| Consumer protection | Real Pact JVM tests, immutable V3 contracts, explicit required pins, exact interaction coverage; [contract guide](docs/contracts.md) |
| Release gate | Every published baseline and protected consumer, full-manifest evidence, current registry epoch, fenced attempts, observed activation and recovery; [policy](docs/releases.md) |
| Version coexistence | Fixed `/v1` and `/v2` Orders routes, adapted invoice client using BigDecimal, verified migration; [migration guide](docs/migration.md) |
| Reusable tooling | Generated Java management SDK, bounded transport/error helpers, independent reference application; [SDK guide](docs/sdk.md) |
| Functional interface | Registry uploads, comparison/advice, consumer expectations, release decisions/history/journals, health and monitoring links; [UI guide](docs/interface.md) |
| Observability | Micrometer, Prometheus, Grafana, bounded labels, correlation logs, real latency/error/version traffic; [monitoring guide](docs/monitoring.md) |
| Local resilience | Provider continues serving while Nexus is down; database readiness, monitoring outage, interrupted release and explicit recovery checks |

## Real application views

The interface separates potential impact, actual contract failures, release decisions, and observed deployment. These screenshots were captured during the passing Phase 11 run, not from mocked data.

[View the compatibility report and migration guidance](outputs/phase11-screenshots/compatibility.png).

![Measured traffic from the activated provider](outputs/phase11-screenshots/release-dashboard.png)

## Architecture

```mermaid
flowchart LR
    Browser[React interface] --> Nexus[Spring Boot control plane]
    SDK[Generated Java SDK] --> Nexus
    Nexus --> DB[(PostgreSQL)]
    Nexus --> Diff[oasdiff subprocess]
    Runner[Trusted host runner] -->|evidence and fenced transitions| Nexus
    Runner -->|Pact verification and Docker activation| Provider[Orders provider]
    Invoice[Invoice v2] -->|/v2/orders| Provider
    Fulfillment[Fulfillment v1] -->|/v1/orders| Provider
    Prometheus -->|scrapes| Nexus
    Prometheus -->|scrapes| Provider
    Grafana -->|queries| Prometheus
```

Nexus is a modular monolith. The provider serves traffic independently; Docker access belongs to the host runner. Flyway owns the schema. Spring dependency management stays inside backend/provider modules, while Pact and the generated SDK retain separate verified dependencies. The frontend is served by Nexus from one origin. The backend has no Docker socket. The private runner credential is configured only in the backend and host runner, never in browser code.

[Architecture and decisions](outputs/ARCHITECTURE.md) explain identity, trust, freshness, lifecycle guards, and failure handling. [Research](outputs/RESEARCH.md) records the build-versus-reuse rationale. Pins live in POMs, npm lockfiles, the [toolchain lock](tools/toolchain-lock.json), and [image lock](infra/images.lock.json).

## Verify and develop

```sh
python3 scripts/bootstrap-local.py
./scripts/verify.sh
```

The current suite uses a fresh isolated `nexus-check-p11-*` database/provider, runs JVM/PostgreSQL, frontend, SDK, Pact, browser, monitoring, and real release checks, repeats the seed/scenario, and cleans only its own resources. Logs, source hashes, measurements, and screenshots stay under `work/evidence/phase11/<run>/`. A failed check exits nonzero. Run builds serially in one checkout.

**Latest local acceptance:** 125 automated tests, 25 browser checks, 57 reproducible SDK sources, and real deployment/recovery/migration checks passed in one full run. See the [portfolio verification results](outputs/PORTFOLIO_RESULTS.md) for the final rerun and counting rules, and the [Phase 11 report](outputs/PHASE11_REPORT.md) for the preceding complete run.

[Development](docs/development.md) documents focused commands and troubleshooting. [CI](docs/ci.md) describes the checked-in manual workflow for a trusted macOS ARM64 Docker runner; it invokes the same command and has not been executed remotely. [Project state](outputs/PROJECT_STATE.md) and phase reports record observed verification rather than claiming a hosted build badge.

## Verified scope and measurements

| Evidence | Verified scope |
| --- | --- |
| Automated tests | 125: 73 backend, 6 SDK, 11 consumer/selection, 6 provider, 12 frontend, 17 local helpers |
| Browser / real release checks | 25 browser assertions and 16 recorded release checks; separate, overlapping end-to-end evidence |
| Compatibility cases | 30 profile/engine/safety tests, including 15 recorded valid-spec comparisons: 9 BLOCK and 6 ALLOW |
| Consumers and versions | Two reference consumers, two API versions, one verified invoice migration while fulfillment remains on v1 |
| Blocked release scenarios | Four distinct categories: removed money field, runtime type mismatch, omitted supported v2, and protected retirement |
| Successful activation attempts | Four in the acceptance run: two v1 activations, one coexistence activation, one gated coexistence restore |
| SDK | 47 management operations; 57 Java files identical across three generations and the compiled inventory |

Final rerun `20261129T210045Z-96d9c8` measured compatibility p50 **97.9 ms** and p95 **230.3 ms** across 20 warm sequential requests. A 100-request/four-worker normal provider workload measured p95 **145.2 ms** with zero errors; a controlled 240-request workload observed all 48 intentional errors and zero unexpected responses. These measurements used an Apple M3 / 16 GiB workstation with other local stacks running. The [final results](outputs/PORTFOLIO_RESULTS.md) include exact conditions, counting rules, and source evidence. These local counts describe the fixed reference scenario; they do not establish production capacity or exhaustive compatibility. [Resume accomplishments](docs/accomplishments.md) map the engineering work to source files and qualifications.

## Monitoring choices

The release demo includes its own active-provider dashboard on port 3002. A separate sandbox can demonstrate controlled errors and delay without changing any activated provider:

```sh
./scripts/monitor.sh up
./scripts/monitor.sh traffic
```

That sandbox uses [Grafana on port 3001](http://localhost:3001/d/nexus-overview/nexus) and provider port 18081. Its metrics do not represent a release or migration. Two-minute rate windows and five-second scrapes mean idle traffic can produce zero rates or undefined latency/share. The [performance notes](docs/performance.md) distinguish observed small workloads from capacity claims.

## Deliberate limits

- Single-developer local operation; no public authentication, multi-tenancy, cloud dependency, or distributed deployment scheduler.
- A fixed Orders runner and two consumer examples; registering an API does not make Nexus a general gateway or executable provider platform.
- Trusted local runner credentials and Docker/database owners. The backend validates evidence consistency; it does not cryptographically attest external execution.
- Conservative global registry freshness/freeze; no force-release override or automatic reservation expiry. Existing contract pins cannot be replaced in place.
- Explicit supported OpenAPI subset and selected Pact interactions, not exhaustive compatibility or API behavior proof.
- Fixed-port replacement has downtime. Tracing, canaries, generic same-line contract promotion, and cross-platform host validation are deferred.

## Repository map

```text
backend/          Control plane, Flyway migrations, integration tests
web/              React/TypeScript interface
examples/         Provider, real consumer clients/Pacts, standalone SDK use
sdk/java/         Generated management-client build and transport helpers
api/              Canonical management OpenAPI and example specifications
infra/            Pinned Docker builds, Compose, Prometheus/Grafana
scripts/          Bootstrap, development, demo, and acceptance commands
tests/            Browser and local-runner regression checks
docs/             API, SDK, demo, migration, monitoring, and development guides
outputs/          Research, architecture, acceptance mapping, phase evidence
work/             Ignored tools, caches, credentials, and raw test artifacts
```

See [third-party notices](THIRD_PARTY_NOTICES.md) for dependency attribution. No project-wide redistribution license has been selected for original Nexus source. Remote publication and that license choice remain owner-controlled; local development commands never publish the project.
