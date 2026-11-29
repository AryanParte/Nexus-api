# Local development

## Prerequisites and first start

Use Docker with Compose v2 and Python 3.11 or newer. Keep Docker running for the application and PostgreSQL tests. Initial downloads need network access; application requests use local services. No cloud account is required.

From the project root:

```sh
./scripts/dev.sh up
```

This builds the UI and backend inside pinned Docker stages, creates a private `.env` if absent, starts PostgreSQL, applies Flyway migrations, and waits for the application readiness check. Open `http://localhost:9080` and expand Connection details to see the persisted installation UUID.

The default application port is 9080. Database port 15433 is used only in explicit host development mode. These defaults avoid the other local project's 8080–8082/15432 ports. Existing unrelated Docker projects are never part of Nexus cleanup commands.

## Everyday commands

| Command | Effect |
| --- | --- |
| `./scripts/dev.sh up` | Build current source, start stack, wait for readiness |
| `./scripts/dev.sh status` | Show this stack's services and health |
| `./scripts/dev.sh logs` | Show the last 100 log lines per service |
| `./scripts/dev.sh restart` | Restart existing containers and wait for readiness |
| `./scripts/dev.sh build` | Build image without starting it |
| `./scripts/dev.sh down` | Remove this stack's containers/network, retain its database volume |

Use `up` after source changes; `restart` alone does not rebuild the application. Configuration changes that affect container settings also require `up`. PostgreSQL initializes credentials only on a new volume: changing the password in `.env` does not change an existing database user's password.

## Host development loop

The supplied host bootstrap is tested on macOS ARM64, using Python 3.11+. It installs checksum-verified Temurin 25.0.5.1+2, Maven 3.9.11, and Node 24.22.3/npm 11.19.1 under `work/toolchains/`. It does not change system Java/Node or shell configuration. The default Docker workflow remains available without these host installations.

```sh
python3 scripts/bootstrap-local.py
./scripts/dev.sh down
./scripts/dev.sh db
./scripts/npm-local.sh --prefix web ci
```

In two terminals, from the project root:

```sh
./scripts/dev.sh backend
```

```sh
./scripts/dev.sh web
```

Open `http://127.0.0.1:5173`. Vite proxies relative `/api` and `/actuator` requests to the backend; the backend helper adds the two exact local Vite origins. The DB helper explicitly exposes PostgreSQL on `127.0.0.1:15433`. The default full stack never publishes a database port.

Stop both terminal processes with Ctrl-C, then run `./scripts/dev.sh down` before returning to `./scripts/dev.sh up`. The same database volume is retained across these modes.

## Configuration and local boundary

`.env.example` documents the launcher settings. `dev.sh` creates `.env` with owner-only permissions and random database/runner credentials. It reads plain `KEY=value` lines; avoid shell expressions/interpolation. `.env` values override inherited launcher variables consistently for both Compose and host processes. Keep the file between restarts and out of version control.

| Launcher setting | Default |
| --- | --- |
| `NEXUS_DB_PASSWORD` | Required; generated on first start |
| `NEXUS_RUNNER_TOKEN` | Private 32-byte random token; added to existing installations when absent |
| `NEXUS_HTTP_PORT` | 9080, valid range 1024–65535 |
| `NEXUS_DB_PORT` | 15433 in host development only |

Backend-specific pool, timeout, upload, and allowed-origin settings are documented in [backend/README.md](../backend/README.md). The allowed origins are exact loopback HTTP(S) origins. The application binds to loopback in host mode, and Compose publishes only loopback. There is no user authentication or multi-tenant access model.

Unsafe HTTP methods require `X-Nexus-Request: 1`, an allowed `Origin` when present, a concrete JSON or multipart media type, and a known `Content-Length` within the configured limit. Unknown-length/chunked mutations return 411; oversized declared lengths return 413. Registry mutations are available in Phase 3; see [registry guide](registry.md) for bounded uploads, immutable revisions, and validation.

The application logs structured request IDs, status, method, and duration without request bodies, query strings, or credentials. Only Actuator health and Prometheus metrics are exposed. `/actuator/health/liveness` is independent of the database; `/actuator/health/readiness` includes it. `/api/v1/system` queries PostgreSQL on each request and returns a safe 503 on failure.

## Build and verification

```sh
./scripts/npm-local.sh --prefix web ci
./scripts/npm-local.sh --prefix web test
./scripts/npm-local.sh --prefix web run build
./mvnw -B -ntp clean verify
```

Build the frontend first so its assets are packaged into `backend/target/nexus-backend-0.1.0-SNAPSHOT.jar`. Maven tests need Docker: a missing Docker runtime fails instead of silently skipping database integration tests. The Unix Maven wrapper uses the bootstrapped JDK when available and keeps its distribution/dependency cache under `work/m2/`. The unmodified Windows wrapper is not part of the verified host workflow.

For complete current acceptance:

```sh
./scripts/verify.sh
```

The command installs locked npm dependencies and local Chromium if missing, runs the tests, then creates a uniquely named `nexus-check-*` project on an available loopback port. Only this disposable project's containers/network/volume are removed at the end. No Git command is used. A failed prerequisite or check produces a nonzero exit code and a failed evidence report; it cannot count as a pass.

Each run writes logs, a machine-readable report, hashes of relevant source files, resolved backend dependencies, runtime image identity, and browser screenshots under `work/evidence/phase11/<run>/`. Browser checks verify the actual served production UI, desktop/mobile layout, refresh/details, and error/retry states. The controlled browser 503 is distinct from the real database outage/recovery checks in the Compose workflow.

Focused commands:

```sh
python3 -B -m unittest discover -s tests/local -v
./scripts/mvn-local.sh -f backend/pom.xml test
./scripts/npm-local.sh --prefix web test
./scripts/npm-local.sh --prefix tests/browser run check
```

The last command expects a running application at `http://127.0.0.1:9080`, installed browser dependencies, and downloaded Chromium. `NEXUS_BASE_URL` can select another loopback port. Screenshots and browser evidence default to `work/evidence/phase2-browser/`.

## Reset and troubleshooting

Normal `down` preserves data. For an intentional clean start that deletes only the Nexus local database, first stop any host backend/web processes, then run:

```sh
docker compose --env-file .env -p nexus-local -f infra/compose.yaml down --volumes
./scripts/dev.sh up
```

This deletes `nexus-local_postgres_data`, including the installation identity and registered data. Do not use global Docker prune commands. Retain `.env` unless deliberately replacing credentials for the new volume.

If startup fails, use `./scripts/dev.sh status` and `./scripts/dev.sh logs`. A password mismatch often indicates an existing volume initialized with different credentials. Restore the original `.env` or intentionally reset only disposable data. A busy 9080 port can be changed with `NEXUS_HTTP_PORT` in `.env`; a busy 5173 port makes Vite fail clearly rather than silently move.

If host tests cannot find Docker, ensure Docker is running and `docker context show` selects the intended daemon. The helpers derive `DOCKER_HOST` from that context when it is not explicitly set. If Java/Node versions are wrong, run the bootstrap and use the helpers rather than global binaries. For a failed verification run, start with its `report.json` and the log named in the failing check.

Full Windows/Linux host development and deployment outside the local machine remain unverified. Database-backed status, bounded Micrometer metrics, and the local Prometheus/Grafana dashboards are implemented.

Compatibility analysis and report semantics are documented in [compatibility.md](compatibility.md). Migration V3 adds immutable analysis records; do not modify applied V1/V2/V3 migrations.

Phase 5 adds immutable Pact contracts and verification evidence through migration V4. See [contracts.md](contracts.md). The root Maven aggregator also builds/tests the independently managed example consumer/verifier and provider modules.

Phase 6 migration V5 adds release decisions, required contract pins, fenced reservations, published baselines, and an immutable event journal. Do not edit applied migrations V1–V5. [Release policy and recovery](releases.md) documents the privileged runner endpoints, conservative registration freeze, idempotency, and explicit recovery. The fixed host runner implements automated provider activation and explicit recovery; see [demo.md](demo.md).

Phase 7 adds `sdk/java` and `examples/sdk-usage` to the Maven reactor without changing the database schema. See [the Java SDK guide](sdk.md) for deterministic regeneration, independent builds, real HTTP usage, and error handling. The full verifier executes the example on its disposable stack; standalone example runs create draft registry data on the selected instance.

Phase 8 adds the functional management interface and bounded release history reads without changing schema V5. See [interface.md](interface.md). Its browser workflow mutates only the verifier’s disposable registry; the main workspace is not seeded.

## Monitoring

Run `./scripts/monitor.sh up` for the optional local Prometheus/Grafana stack and independent reference-provider sandbox. `./scripts/monitor.sh traffic` records a bounded real workload. `./scripts/monitor.sh down` removes only monitoring containers and preserves volumes. See [monitoring.md](monitoring.md) for ports, logs, metric definitions, and measured verification. The current full verifier includes these monitoring regressions and uses its own disposable resources.

## Phase 10 release demo

Use `./scripts/verify.sh` for the current full suite. It adds the real fixed deployment runner and CLI scenario to the Phase 9 checks, with isolated `nexus-check-p11-*` resources and logs in `work/evidence/phase11/`. Use `./scripts/demo.sh up`, `seed`, and `scenario` for a persistent independent installation. See [demo.md](demo.md) and [migration.md](migration.md).
