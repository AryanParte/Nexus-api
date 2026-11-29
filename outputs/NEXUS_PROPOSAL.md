# Nexus MVP proposal

Nexus should demonstrate one complete engineering workflow: evolve an API, explain the compatibility risk, verify real consumer expectations, block an unsafe replacement, and migrate consumers while the old API remains available.

The recommended implementation is a Java control plane with a small React interface, PostgreSQL persistence, oasdiff for structural analysis, and Pact for consumer verification. Its distinctive work is connecting evidence to consumer impact and an enforceable local release decision. This is a portfolio MVP for platform engineering, not an attempt to reproduce a commercial API management suite.

Research date: November 28, 2026. Status: Phase 1 complete and verified; later phases are not started. Interview walkthrough preparation is excluded. See [Phase 1 results](PHASE1_REPORT.md).

## Recommended scope

| Include in the MVP | Concrete outcome |
| --- | --- |
| API registry | Upload self-contained OpenAPI documents; retain immutable revisions, version lines, lifecycle metadata, and history. |
| Compatibility analysis | Explain breaking and informational changes with operations, schema locations, engine rule IDs, and potentially affected registered consumers. |
| Real consumer contracts | Two Java consumer examples generate Pact files from tests of their actual client code. Verify those files against the running candidate provider. |
| Release protection | A local release command must obtain a valid Nexus decision before activating the exact tested provider artifact. Missing or stale evidence blocks activation. |
| Version coexistence | Explicit v1 and v2 paths in the reference API; consumers choose their version deliberately. |
| Developer tooling | One generated Java client for the Nexus management API, a working integration example, and a documented release/check command. |
| Observability | Provider and platform metrics, structured logs, and a provisioned Grafana dashboard for request rate, errors, latency, and version traffic share. |
| Usable interface | Registry, version detail, compatibility report, consumer evidence, release history, and a monitoring link. |
| Reproducible demonstration | Local Compose environment, repeatable seed/scenario commands, automated acceptance checks, migration guide, and a professional project README. |

Defer a generic gateway, dynamic routing, canary releases, automatic rollback, Pact Broker, Kubernetes, OCI deployment, distributed tracing infrastructure, multiple SDK languages, multi-tenancy, enterprise identity, and arbitrary user-supplied test execution. Use deterministic migration templates and an authored example rather than generated AI advice.

## Recommended technology baseline

| Responsibility | Choice |
| --- | --- |
| Backend | Eclipse Temurin Java 25 LTS, Spring Boot 4.1.x, Spring MVC, Maven Wrapper |
| Persistence | PostgreSQL 17 with a current patch, Flyway, Spring Data JPA |
| Specification profile | OpenAPI 3.0.3 and 3.0.4; JSON/YAML; local fragment references; common REST/JSON schemas |
| Comparison | Pinned oasdiff CLI packaged in the backend image, behind a Java adapter |
| Contract testing | Stable Pact JVM, local files, standalone JUnit 5 HTTP verifier |
| UI | React, TypeScript, Vite; static build served by Nexus |
| SDK | OpenAPI Generator Java native HTTP client |
| Monitoring | Actuator, Micrometer, Prometheus, Grafana OSS |
| Tests | JUnit, PostgreSQL Testcontainers, Pact, a small browser acceptance suite |
| Runtime | Docker Compose; no paid services or cloud account |

The first checkpoint verified Java 25/Pact compatibility and pinned exact patches, archive checksums, the database image digest, and generator options. Java 21 fallback was not needed. Supporting evidence and alternatives are in [the research](RESEARCH.md).

## The release distinction

Replacing v1 must preserve v1's supported schema guarantees and registered consumer contracts. Introducing v2 may intentionally change the contract, provided v1 remains available and verified. A v1-to-v2 migration comparison explains changes; it does not prohibit creating v2.

The local release workflow enforces this distinction. It does not claim to prevent a local administrator from bypassing the workflow or to provide a secure enterprise deployment service.

## Implementation order

There are eleven chunks, each with a demonstrable exit condition: prove integrations; establish the local foundation; add the registry; integrate compatibility reports; add consumers and Pact; enforce release decisions; provide the SDK; build the UI; add monitoring; complete release/coexistence automation; finish acceptance and documentation. Detailed dependencies and completion criteria are in [the roadmap](ROADMAP.md).

The first vertical milestone is an API upload and an understandable real diff. The second is an unsafe release rejected using real consumer evidence. The final milestone is a repeatable migration demonstration with working monitoring.

## Planning documents

- [Phase 1 results](PHASE1_REPORT.md) and [verification evidence](PHASE1_EVIDENCE.json).

- [Research and scope](RESEARCH.md): existing solutions, tradeoffs, primary sources, limitations, and stack selection.
- [Architecture](ARCHITECTURE.md): system boundaries, data model, release semantics, security, and decisions.
- [Implementation roadmap](ROADMAP.md): eleven manageable chunks with dependencies and acceptance conditions.
- [Demonstration and acceptance](DEMO_ACCEPTANCE.md): the interview scenario, test matrix, and definition of done.
- [Project state](PROJECT_STATE.md): durable handoff, restrictions, decisions, progress, and next actions.

All development and documentation must remain local. The user owns every Git operation and all eventual publication. Approval to implement does not authorize initializing a repository, staging, committing, branching, pushing, opening a pull request, creating a remote repository, or publishing through any integration.
