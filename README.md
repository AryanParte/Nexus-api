# Nexus

**Evolve APIs without losing sight of the applications that depend on them.**

Nexus is a local API lifecycle and compatibility platform in development. Its intended workflow combines immutable OpenAPI revisions, structural compatibility analysis, real consumer contracts, and a release policy that protects supported API versions.

The current application is the **Phase 8 API lifecycle workspace**: a Spring Boot service, PostgreSQL migrations, a functional React management interface, and a reproducible local runtime. Phase 1 separately proved the oasdiff, Pact, and generated Java client integrations. The management API registers APIs, immutable OpenAPI revisions, and consumer bindings, and persists compatibility reports with potential consumer impact and migration guidance. The backend now makes evidence-bound release decisions and manages fenced activation attempts. The interface supports registry uploads, comparison reports, consumer expectations, and release evidence. Automated provider activation remains Phase 10.

## Run locally

Prerequisites: Docker with Compose v2, Python 3.11+, and an internet connection for the first dependency/image downloads. The default workflow builds everything inside Docker; no host Java or Node installation is required.

```sh
./scripts/dev.sh up
```

Open **http://localhost:9080**. The helper creates a private, ignored `.env` with a random database password and private runner credential. The application serves its UI and API together; PostgreSQL stays on the internal Docker network. The interface reports an actual database query and a persistent installation identifier.

```sh
./scripts/dev.sh status
./scripts/dev.sh logs
./scripts/dev.sh down
```

Ordinary shutdown preserves the database. Edit `.env` to change the application port before starting. The helper consistently uses `.env` values rather than inherited variables for these settings. This is a single-developer local deployment, without user accounts or public hosting support.

## What works today

| Capability | State |
| --- | --- |
| Local application and persistent PostgreSQL | Working; Flyway initializes and validates the schema |
| Functional management interface | Registry, comparison, consumers, release decisions/history, and live connection dashboard; see [interface guide](docs/interface.md) |
| Health, readiness, safe API errors, request IDs | Working; database failure removes readiness while liveness remains available |
| Local mutation safeguards | Working; explicit request header, exact browser origins, fixed-length bounded requests |
| oasdiff compatibility analysis | Working persisted reports, native JSON export, consumer snapshots, and migration guidance; see [compatibility guide](docs/compatibility.md) |
| Pact consumer/provider testing | Real consumer contracts, immutable registration, and provider-verification evidence; see [contract guide](docs/contracts.md) |
| Generated Java management SDK | Working native Java client, deterministic generation, standalone HTTP example; see [SDK guide](docs/sdk.md) |
| Registry, immutable versions, consumer bindings | Working management API; see [registry guide](docs/registry.md) |
| Release gate, fenced attempts, verified migration completion | Working backend API; see [release guide](docs/releases.md). Automated provider activation is Phase 10 |
| Usage metrics and monitoring dashboards | Planned |

## Architecture

```mermaid
flowchart LR
    Browser[Browser] -->|localhost:9080| Nexus[Spring Boot\nAPI + static React UI]
    Nexus -->|JDBC / internal network| DB[(PostgreSQL)]
    Java[Java management SDK] -->|HTTP| Nexus
    Nexus --> Engine[oasdiff local process]
    Nexus --> Health[Readiness + liveness\nStructured request logs]
```

The main application is a modular monolith. Flyway owns database changes; the first migration creates a durable installation record. The Maven aggregator keeps Spring Boot dependency management inside the backend module so later standalone Pact/SDK modules can retain their verified dependency sets. Compatibility subprocesses, immutable consumer evidence, and release policy are integrated. A credentialed local runner submits verification and lifecycle observations; the backend has no Docker access.

## Develop and verify

The pinned host bootstrap currently supports macOS ARM64. The Docker runtime is the default route on other hosts; full cross-platform verification has not yet been performed.

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase8.sh
```

The verification command runs backend tests against real PostgreSQL, frontend tests and build, local-command regression tests, and Chromium desktop/mobile checks. It builds an isolated Compose stack, recreates containers while preserving data, stops/restarts its own database, checks recovery, and removes only its disposable resources. Reports and logs go to a new `work/evidence/phase8/<run>/` directory. It does not stop your `nexus-local` workspace.

See [development instructions](docs/development.md) for the host development loop, configuration, troubleshooting, and explicit reset procedure. Phase 1 can be reproduced independently with `python3 scripts/bootstrap-phase1.py` followed by `./scripts/verify-phase1.sh`.

## Project map

```text
backend/          Spring Boot service, Flyway migration, integration tests
web/              React + TypeScript application and focused UI tests
infra/            Pinned Docker build and Compose runtime
scripts/          Local bootstrap, development, and verification helpers
tests/            Browser and local-command regression checks
sdk/java/         Independently managed generated Java management client
examples/         Real consumers, Pact verifier, Orders provider, SDK usage example
tools/            Host toolchain version/checksum inventory
spikes/phase1/    Verified compatibility, contract, provider, SDK experiments
docs/             Development guide
outputs/          Research, architecture, roadmap, phase reports and evidence
work/             Ignored toolchains, caches, and local verification artifacts
```

[Architecture](outputs/ARCHITECTURE.md), [research](outputs/RESEARCH.md), [roadmap](outputs/ROADMAP.md), and [current project state](outputs/PROJECT_STATE.md) capture the scope and remaining work. Phase evidence distinguishes working integrations from planned features.

Nexus runs locally. The owner authorized publication of the verified Phase 8 source snapshot to [AryanParte/Nexus-api](https://github.com/AryanParte/Nexus-api). Monitoring and the complete automated release demonstration remain planned work.
