# Nexus backend foundation

This is the main Spring Boot application, separate from the Phase 1 fixture provider. It implements startup configuration, PostgreSQL/Flyway initialization, readiness/liveness, a small system-status API, structured errors, and local browser mutation protections. Phase 3 adds API registration, immutable specifications, and consumer bindings; see `../docs/registry.md`. Phase 4 adds persisted compatibility reports and consumer snapshots; see `../docs/compatibility.md`.

## Build and test

From the workspace root, with the local toolchain and Docker available:

```sh
./scripts/mvn-local.sh -f backend/pom.xml test
./scripts/mvn-local.sh -f backend/pom.xml package
```

Tests use real PostgreSQL 17.12 through Testcontainers 2.0.5. A missing Docker runtime is a failure, not a skipped database test. The main jar is `backend/target/nexus-backend-0.1.0-SNAPSHOT.jar`.

The module independently inherits Spring Boot 4.1.3 dependency management. Root aggregation does not propagate this BOM to standalone Pact/SDK modules. Java 25 was verified in Phase 1. Flyway's PostgreSQL database module is explicit.

## Configuration

| Variable | Default or requirement |
| --- | --- |
| `NEXUS_BIND_ADDRESS` | `127.0.0.1`; containers set `0.0.0.0` with loopback-only host publishing |
| `NEXUS_PORT` | `9080` |
| `NEXUS_DB_URL` | `jdbc:postgresql://127.0.0.1:15433/nexus` |
| `NEXUS_DB_USER` | `nexus` |
| `NEXUS_DB_PASSWORD` | Required and nonblank; no committed default |
| `NEXUS_RUNNER_TOKEN` | At least 32 characters for runner-only endpoints; disabled if absent/short |
| `NEXUS_DB_POOL_SIZE` | `5`, bounded to 1–16 |
| `NEXUS_ALLOWED_ORIGINS` | `http://localhost:9080,http://127.0.0.1:9080` |
| `NEXUS_MAX_UPLOAD_BYTES` | `1048576`, bounded to 1 KiB–10 MiB |

Spring's `SERVER_ADDRESS` and `SERVER_PORT` also work. Allowed origins must be exact HTTP(S) origins for `localhost` or `127.0.0.1`, without paths, queries, fragments, or wildcards. A Vite development proxy can use an explicitly added `http://localhost:5173`/`http://127.0.0.1:5173` origin; this is a configuration choice rather than permissive CORS.

The Hikari pool has bounded connection/validation timeouts; PostgreSQL driver connection and socket timeouts are set. Invalid configuration fails before a database connection is attempted. Flyway validation/migration must succeed before the application becomes usable; Flyway clean is disabled.

## HTTP contract

`GET /api/v1/system` returns:

```json
{
  "name": "Nexus",
  "version": "0.1.0",
  "status": "UP",
  "installationId": "<persistent UUID>",
  "startedAt": "<current process start timestamp>",
  "database": {"status": "UP"},
  "schemaVersion": "5"
}
```

The installation UUID is created by `V1__platform_installation.sql` and survives application/database restarts when the PostgreSQL data volume is retained. The application queries that record on each status request; it does not return a cached success when the database is unavailable. Schema version is captured after successful startup migration rather than performing Flyway metadata scans for every request.

`GET /actuator/health/liveness` reports application liveness independently of PostgreSQL. `GET /actuator/health/readiness` includes the database. Database failure produces readiness HTTP 503 while liveness remains HTTP 200. System status returns a safe `DATABASE_UNAVAILABLE` HTTP 503. Only Actuator health is exposed; environment, config, and other management endpoints are inaccessible.

Errors use `application/problem+json` with `type`, `title`, `status`, `detail`, `instance`, `code`, and `requestId`. API 400/404/405/411/413/415 errors have stable codes. Unexpected failures return a generic 500 without exposing exception messages or stack traces. A safe supplied `X-Request-Id` is propagated; otherwise a UUID is generated. Request logs are structured JSON with ID, method, status, and duration, excluding bodies, query strings, and credentials.

The production React build is copied from `web/dist` to the jar's static resources. Build the frontend first for the complete application package. No SPA fallback intercepts unknown API paths.

## Local mutation boundary

Every non-GET/HEAD/OPTIONS request requires `X-Nexus-Request: 1`. Browser requests carrying `Origin` must match the configured origin list exactly. JSON (including application `+json`) and multipart content types are accepted; simple form/text content and wildcard content types are rejected. CORS headers are not enabled.

Mutations require a fixed `Content-Length`. Unknown-length/chunked mutation bodies are rejected with HTTP 411 `LENGTH_REQUIRED`; lengths above the configured ceiling receive HTTP 413. Servlet multipart limits use the same ceiling. Phase 3 exposes JSON registry mutations and a bounded specification upload wrapper. A bounded streamed specification reader must be implemented before relaxing the fixed-length restriction for future uploads.

These controls protect a single-developer local workflow from unsolicited browser mutations. They are not user authentication or public-deployment authorization. The mutation/error fixture routes used in tests are test-scope classes and are not packaged into the application jar.

## Verified tests

Nine test methods exercise Flyway on PostgreSQL, stable installation identity across two real Spring application contexts, truthful readiness/liveness during database loss, consistent safe HTTP errors, exact-origin/header/media protections, fixed-length and chunked upload rejection, bounded request IDs, and startup rejection of invalid configuration. The chunked case sends a real unknown-length HTTP request larger than the configured ceiling. The tests include successful mutations against a test-only controller so the protection checks do not pass merely because no route exists.

Phase 3 adds seven registry integration tests. Phase 3 established 16 tests. Phase 4 brings the complete backend to 52 tests, including the promoted 30 engine/profile cases and six report integration tests. V2 adds registry tables, uniqueness/foreign-key constraints, immutable specification triggers, and transactional audit events.

Phase 5 adds five contract/evidence integration tests (57 backend tests total), immutable Pact registration and local-runner evidence checks. The root aggregator also runs seven independently managed consumer tests and two provider fixture tests. See `../docs/contracts.md` for the trust boundary; accepted attestations do not authorize release.

Phase 6 adds thirteen release integration tests (70 backend tests total), required contract selection, authenticated runner evidence, all-baseline policy, fenced attempts, publication, deprecation, migration completion, retirement, restore, and recovery. V5 preserves earlier migrations. See `../docs/releases.md`; actual Docker activation is delegated to the future Phase 10 runner.

Phase 8 adds one bounded release-history integration test (71 backend tests total). Decision and attempt history reads support the functional interface and SDK; schema V5 and all mutation/runner authorization boundaries are unchanged.

Phase 9 adds the read-only Prometheus scrape endpoint, bounded HTTP meter tags, analysis/engine timers, and release-evaluation timers. The backend suite now has 73 tests. See `../docs/monitoring.md` for counter semantics; evaluation counts include retries and are not deployment counts.
