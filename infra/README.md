# Local runtime

The Phase 2 Compose stack runs Nexus and PostgreSQL. Nexus serves the built React application and management endpoints from the same origin. PostgreSQL has no published host port in the default stack.

Use the root development helper to create the private `.env` file, then start the stack. The underlying Compose command, from the project root, is:

```sh
docker compose --env-file .env -p nexus-local -f infra/compose.yaml up --build -d --wait
```

`NEXUS_DB_PASSWORD` is required; Compose rejects missing/empty configuration rather than using a committed default password. `NEXUS_HTTP_PORT` defaults to `9080`, published only on `127.0.0.1`. The app container always listens on port 9080; its mutation-origin allowlist uses the selected external port.

For host backend development, start only PostgreSQL with the additional override:

```sh
docker compose --env-file .env -p nexus-local \
  -f infra/compose.yaml -f infra/compose.dev.yaml up -d --wait postgres
```

This deliberately publishes PostgreSQL on `127.0.0.1:${NEXUS_DB_PORT:-15433}`. Host backend configuration must use that port and the same local database password. The default database and user names are both `nexus`.

## Readiness and persistence

PostgreSQL's health check runs `pg_isready`; Nexus starts after the database is healthy. Flyway migrations must finish before the application becomes ready. The app health check calls `/actuator/health/readiness` using a small compiled Java class, so the runtime image needs no curl installation. The separate `/actuator/health/liveness` endpoint is available for distinguishing an application process failure from database unavailability.

The `postgres_data` named volume preserves the installation record and future registry data across restarts and ordinary `docker compose down`. The project name scopes the volume to Nexus. Running `down --volumes` for this project deletes its database data; this is a deliberate reset, not a normal shutdown. Do not use global Docker cleanup commands.

Changing the configured password does not alter credentials inside an existing PostgreSQL volume. Preserve the original local `.env` between restarts, or explicitly reset this project's disposable development data when that is intended.

## Image construction

`Dockerfile` builds the frontend with Node 24.22.3, packages the backend with Maven 3.9.11 on Temurin 25.0.5.1, and runs the final JAR on the matching JRE. Only the Maven distribution is copied from the Maven image; its older bundled JDK is not used. All remote stages and PostgreSQL are pinned to immutable multi-platform image digests in the files and recorded in `images.lock.json`.

The runtime uses UID/GID 10001, a read-only filesystem with a bounded writable temporary directory, no additional Linux capabilities, and no Docker socket. The default stack contains no gateway, monitoring services, or remote deployment integration.

`.dockerignore` excludes local toolchains, caches, build output, credentials, evidence, and Phase 1 experiments from the build context. Tests run in the host verification workflow; the image build packages the already tested source and skips Docker-dependent backend tests inside the build container.

Image references come from the official [Node](https://hub.docker.com/_/node), [Maven](https://hub.docker.com/_/maven), [Eclipse Temurin](https://hub.docker.com/_/eclipse-temurin), and [PostgreSQL](https://hub.docker.com/_/postgres) repositories. Updating a version requires updating its digest and rerunning the foundation verification.

Phase 6 passes `NEXUS_RUNNER_TOKEN` privately from `.env` to the backend. `dev.sh` generates it if missing and preserves existing database credentials. Do not expose it to the frontend or include it in evidence. Direct Compose startup without it leaves runner operations disabled. The backend still has no Docker socket; real provider activation automation remains Phase 10.

The optional `compose.monitoring.yaml` overlay adds a separate reference-provider sandbox, pinned Prometheus, and pinned Grafana OSS. Run `scripts/monitor.sh up` from the root. All published ports bind loopback; monitoring has no authority over deployment state. Metrics and Grafana data use their own volumes. See `docs/monitoring.md` for retention, resource limits, ports, and stop commands.
