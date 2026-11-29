# Nexus Phase 2 results

Phase 2 is complete. The main Spring Boot application, PostgreSQL/Flyway foundation, and React interface run locally at **http://localhost:9080**. The interface shows actual backend/database state, supports refresh and retry, and exposes the persisted installation identity in Connection details.

The user authorized this phase. API registration and the full compatibility/release workflow remain subsequent phases. Interview walkthrough preparation is excluded. No Git operations or publication were performed.

## Delivered

- Main Maven aggregator with an independently managed Spring Boot backend; Phase 1 Pact/SDK dependency sets remain isolated.
- PostgreSQL persistence and Flyway V1 migration for a durable installation identity, with migration validation before readiness.
- `GET /api/v1/system`, separate liveness/readiness, structured JSON request logs, safe problem responses, and request IDs.
- Local mutation boundary: explicit request header, exact allowed browser origins, constrained content types, known bounded body length, and bounded startup configuration. Chunked/unknown-length mutations return 411.
- Responsive React/TypeScript shell with actual loading, connected, unavailable, retry, and diagnostic states. The future API registry is explicitly labeled unavailable.
- Production UI hosted by Spring; Vite proxy for host development. Pinned multi-stage Docker build, internal PostgreSQL, loopback-only app port, and durable named volume.
- One-command launcher, checksum-pinned host bootstrap, Maven wrapper, frontend lockfiles, scoped verification, professional root README, and development/reset/troubleshooting documentation.

## Observed verification

Final combined run: **`20261129T010020Z-3de515`**, completed on November 28, 2026 in America/New_York (November 29 UTC). The complete command returned exit code 0.

| Check | Observed result |
| --- | --- |
| Backend tests | 9 passed: 7 real PostgreSQL/HTTP integration tests and 2 startup configuration tests; zero failures/skips |
| Frontend tests | 4 passed; strict TypeScript check and production build passed |
| Launcher regression tests | 4 passed, including consistent environment precedence and invalid configuration |
| Production Chromium checks | All 7 passed: actual API/UUID, desktop/details, refresh, mobile layout, controlled 503, retry recovery, no unexpected browser errors/external requests |
| Development proxy | All 7 browser checks also passed through Vite on 5173 against the real backend |
| Container recreation | App and DB containers were removed and recreated while retaining the volume; installation UUID stayed the same and process start time changed |
| Real database outage | Readiness returned 503, liveness 200, system API 503 with `DATABASE_UNAVAILABLE` |
| Database recovery | Starting PostgreSQL restored readiness and the same installation identity without restarting the app |
| Runtime boundary | No database host port; app port bound to loopback; app UID/GID 10001; read-only filesystem; no Docker socket |
| HTTP boundary | Static assets served; safe 404/request ID; disallowed mutations blocked; valid local request reached normal method validation; Actuator environment not exposed |
| Verifier guard | A separate intentional `PYTHONOPTIMIZE=1` run returned nonzero with an explicit error, preventing assertions from being silently disabled |
| Cleanup | Verification stack and its disposable volume removed; Vite/browser processes stopped; unrelated Docker projects untouched |

The automated test count is **17**, plus the browser and Compose acceptance checks. Phase 1's separately verified 41 tests are preserved, not included in this count or claimed as rerun here.

The browser's injected 503 tests presentation and retry. It is separate from the actual PostgreSQL stop/start scenario, which tests backend readiness and connection recovery. The verification does not substitute a mocked database for the migration or failure tests.

[Machine-readable evidence](PHASE2_EVIDENCE.json) includes the final report, source hashes, browser results, image identity, and supplemental checks. Full logs and dependency trees remain at `work/evidence/phase2/20261129T010020Z-3de515/`. Earlier attempts remain recorded; use the final status and source hashes rather than assuming every directory is a successful run.

## Current interface

These screenshots were captured from the working production application during acceptance:

![Desktop system connection](PHASE2_UI_DESKTOP.png)

[Mobile screenshot](PHASE2_UI_MOBILE.png) · [Unavailable-state screenshot](PHASE2_UI_UNAVAILABLE.png)

## Dependency selection

| Component | Verified version |
| --- | --- |
| Java / Maven | Temurin 25.0.5.1+2 / Maven 3.9.11 |
| Spring Boot | 4.1.3 |
| PostgreSQL | 17.12, immutable image digest |
| Flyway / PostgreSQL JDBC | 12.4.0 / 42.7.14, managed by the backend's Boot BOM |
| Backend JUnit / Testcontainers | 6.0.3 / 2.0.5 |
| Node / npm | 24.22.3 / 11.19.1 |
| React / Vite / TypeScript | 19.3.1 / 8.4.0 / 7.0.2 |
| Vitest | 5.1.2 |
| Playwright / Chromium | 1.65.1 / 159.0.8154.6 |

The Phase 1 fixture's explicit PostgreSQL JDBC 42.7.15 remains unchanged. The main backend deliberately inherits Boot's managed 42.7.14 rather than sharing the spike's dependency graph. Exact archive checksums are in `tools/toolchain-lock.json`; runtime/build image digests are in `infra/images.lock.json`; npm transitive integrity pins are in lockfiles.

Host bootstrap and complete verification were exercised on macOS ARM64. The pinned images have multi-platform manifests; that does not establish full cross-platform application testing. The Unix Maven wrapper selects the local verified JDK and workspace cache. Windows host development remains unverified.

## Run and reproduce

From the project root:

```sh
./scripts/dev.sh up
```

This creates a private `.env` if absent and serves Nexus at http://localhost:9080. The current workspace was rebuilt to include the verified fixes and remains running. `./scripts/dev.sh down` stops it while retaining the database.

To reproduce acceptance with Docker running:

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase2.sh
```

The bootstrap keeps tools inside `work/`; it does not replace system installations. The verifier uses a unique disposable Compose project and an available loopback port, leaving the user's `nexus-local` stack alone. It creates new evidence on each run, fails on failed/missing prerequisites, and independently attempts cleanup even if runtime log collection fails.

See the root `README.md`, `docs/development.md`, and the backend/web/infra READMEs for individual commands and configuration. The launcher uses validated `.env` settings consistently across Compose and host development, avoiding disagreement with exported port/password variables.

## Limits and next phase

This is the platform foundation. The UI is a working connection overview, not the complete API lifecycle dashboard. The sole persistent domain record is the installation identity; registry, version/consumer data, compatibility reports, release enforcement, final management SDK, traffic metrics, and Grafana remain later work.

The default boundary is a single local developer. There is no authentication, public deployment, multi-tenancy, or production operations claim. Fixed-length requests are required; a bounded specification reader and full format/profile validation must accompany Phase 3 upload endpoints. Database failure is reported truthfully, and the UI refreshes on user action rather than continuously polling.

Phase 3 is next: management API shapes, registry, immutable version revisions, lifecycle and consumer binding metadata, bounded validation, database constraints, and conflict handling. It has not started. Add new Flyway migrations rather than modifying V1, preserve the verified dependency boundaries, and retain the user's Git/publication restrictions.
