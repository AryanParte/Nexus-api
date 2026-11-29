# Phase 1 HTTP provider

This disposable integration provider proves Spring Boot 4.1.3 on Java 25 over real HTTP. It is not the Nexus application or the final Orders reference implementation.

From the workspace root:

```sh
scripts/mvn-phase1.sh -f spikes/phase1/provider/pom.xml package
bash -c 'source scripts/toolchain-env.sh && exec java -jar spikes/phase1/provider/target/provider-0.1.0-SNAPSHOT.jar --server.port=18081'
```

The default bind address is loopback. `GET /orders/42` returns the deterministic baseline used by the Pact modules. `--nexus.spike.broken=true` changes only `totalCents` from an integer to a string to prove consumer verification detects a runtime regression. `GET /spike/health` is used by the generated client.

Set `NEXUS_DB_URL`, `NEXUS_DB_USER`, and `NEXUS_DB_PASSWORD` to enable `GET /spike/database`. The endpoint makes an actual PostgreSQL JDBC connection and runs `SELECT version(), 6 * 7`; it reports the server version and probe value 42. Missing configuration or query failure returns 503, never a placeholder success. The PostgreSQL driver is pinned to 42.7.15. Credentials and driver exception text are not returned.

The provider's Spring Boot dependency management remains isolated from the standalone Pact and generated SDK modules. Provider tests intentionally use Boot-managed JUnit; the other modules pin their own test dependencies.

The two provider HTTP tests passed on Temurin 25.0.5.1. They explicitly use the normal, unconfigured-database scenario regardless of inherited environment variables. Positive PostgreSQL connectivity is checked separately through the running provider and generated SDK.
