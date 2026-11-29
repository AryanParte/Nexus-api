# Orders v1 to v2 migration

The demo changes the money representation while preserving the older surface for applications that still need it.

| Surface | Response fields relevant to consumers | Consumer |
| --- | --- | --- |
| `GET /v1/orders/42` | `id`, `status`, `totalCents: 1299`, `currency: "USD"` | Original invoice and fulfillment |
| `GET /v2/orders/42` | `id`, `status`, `total: {"amount":"12.99","currency":"USD"}` | Adapted invoice |

Removing `totalCents` from v1 is incompatible even though fulfillment only reads `id`/`status`. Nexus reports structural incompatibility and the failing invoice contract; fulfillment's passing interaction cannot override that failure. See `api/examples/release/unsafe-v1.json` and the blocked decision in the demo.

Keep v1 intact and add v2. `InvoiceV2Client` validates the decimal string and uses `BigDecimal` so money never passes through a binary floating-point conversion. `InvoiceVersion2Test` executes the actual client against a Pact mock server, generating its new expectation. Fulfillment keeps its v1 client, contract, and binding.

The runner registers the v2 invoice binding and explicitly pins its generated contract. Mark the old invoice binding MIGRATING; this **keeps** it protected. Verify both served surfaces against the same Docker image/configuration/full manifest. Activate coexistence only after structural checks and every currently required Pact interaction pass.

Once the target artifact is confirmed active, run the adapted client against it. `demo.sh migrate` does this before requesting migration completion with the current source/target binding revisions. The backend also requires trusted passing evidence for the target's pinned contract in the active deployment. Only then does the old invoice binding become RETIRED. Repeating migration returns the existing retirement.

The resulting state is v1 fulfillment ACTIVE, v1 invoice RETIRED, and v2 invoice ACTIVE. Both lines stay ACTIVE. A v1-only restore is blocked by `OMITTED_SUPPORTED_LINE`; restoring an older artifact is always a fresh policy evaluation, never a way to remove current consumers' protection. `demo.sh release coexist --restore` demonstrates an eligible restore after migration with fresh evidence for the reduced v1 selection.

Version request share in Grafana is measured traffic; binding status is registered dependency metadata. Neither alone proves every external consumer migrated. The demo covers these two fixed reference clients. Generic same-line contract replacement, notices/sunset dates, SDK generation for arbitrary registered APIs, and retirement of v1 while fulfillment still depends on it are outside this scenario.

See [demo.md](demo.md) for executable commands and [releases.md](releases.md) for the policy and recovery API.
