# Orders reference provider

A separate deterministic Spring Boot provider serves GET /orders/42 and GET /health on port 18081. It is stateless and has no setup callback, database probe, or runtime route to change behavior.

ORDERS_MODE selects normal, removed-money, or wrong-type at startup. Unknown modes fail. The normal response contains id=42, status=PAID, totalCents=1299, and currency=USD. Both negative modes preserve fulfillment fields. The wrong-type mode deliberately violates an unchanged specification, demonstrating why structural analysis alone is insufficient.

Host startup binds loopback by default. The pinned JRE Docker image uses UID10001 and the runner adds loopback publishing, a read-only root filesystem, bounded /tmp, and dropped capabilities. The runner builds once and invokes the exact image ID with a hashed behavior configuration.

Use the repository's Phase 5 verification workflow; see docs/contracts.md. These negative modes are explicit local test fixtures, not production functionality or deployment controls.
