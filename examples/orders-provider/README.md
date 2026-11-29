# Orders reference provider

A separate deterministic Spring Boot provider serves GET /orders/42 and GET /health on port 18081. It is stateless and has no setup callback, database probe, or runtime route to change behavior.

ORDERS_MODE selects normal, removed-money, or wrong-type at startup. Unknown modes fail. The normal response contains id=42, status=PAID, totalCents=1299, and currency=USD. Both negative modes preserve fulfillment fields. The wrong-type mode deliberately violates an unchanged specification, demonstrating why structural analysis alone is insufficient.

Host startup binds loopback by default. The pinned JRE Docker image uses UID10001 and the runner adds loopback publishing, a read-only root filesystem, bounded /tmp, and dropped capabilities. The runner builds once and invokes the exact image ID with a hashed behavior configuration.

Use the repository's Phase 5 verification workflow; see docs/contracts.md. These negative modes are explicit local test fixtures, not production functionality or deployment controls.

Phase 9 adds explicit `/v1/orders/42` and `/v2/orders/42` paths for the monitoring sandbox, Actuator/Prometheus metrics, validated request-ID logging, and opt-in slow/error controls. `/orders/42` retains the real Pact fixture behavior. The v2 money object uses a decimal string; it does not replace the v1 cents field. Five tests cover fixture modes and real HTTP telemetry. See `../../docs/monitoring.md`.

Phase 10 managed releases select `ORDERS_RELEASE_PROFILE=v1|coexist` and an exact `ORDERS_RELEASE_MANIFEST`. The v1 profile serves only `/v1/orders/{id}`; coexist additionally serves `/v2/orders/{id}`. Both disable the legacy route. `/__nexus/release` exposes the declared profile/manifest for runner checks. The default `all` profile preserves the separate sandbox/legacy Pact fixtures. Managed releases set `ORDERS_DEMO_CONTROLS=false`. See [demo guide](../../docs/demo.md).
