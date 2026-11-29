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

## Reference responses and commands

Before, at `http://localhost:18082/v1/orders/42`:

```json
{"id":"42","status":"PAID","totalCents":1299,"currency":"USD"}
```

After, at `http://localhost:18082/v2/orders/42`:

```json
{"id":"42","status":"PAID","total":{"amount":"12.99","currency":"USD"}}
```

`totalCents` is integer minor units; `total.amount` is a two-decimal **major-unit string** for this fixed USD example. The replacement client uses BigDecimal and validates that format. This deliberately differs from the initial planning proposal's `amountMinor` field; do not reinterpret the v2 string as cents or apply the mapping to arbitrary currencies without defining their rules.

On a fresh demo, the complete scenario is `up`, `seed`, `scenario`. To progress manually after `up` and `seed`:

```sh
./scripts/demo.sh release v1
./scripts/demo.sh traffic --invoice-version v1 --rounds 20
./scripts/demo.sh release unsafe  # Expected exit 2; active v1 is preserved.
./scripts/demo.sh release coexist
./scripts/demo.sh migrate
./scripts/demo.sh traffic --invoice-version v2 --rounds 20
./scripts/demo.sh status
```

`migrate` marks the source MIGRATING, runs target traffic, and completes the backend verification check. The automated scenario marks migration before coexistence verification, demonstrating that MIGRATING bindings remain required too. Inspect Consumers to confirm the three final binding states; inspect Releases for SUCCEEDED and no held reservation. Both lines stay supported; this scenario does not deprecate or retire v1.

To exercise actual clients against Pact mocks independently, run `./scripts/mvn-local.sh -f examples/consumers/pom.xml clean verify`. This rebuilds reference artifacts: avoid concurrent acceptance builds. A seeded demo intentionally retains its frozen build; source changes require recovery followed by explicit reset/reseed. Use `./scripts/verify.sh` to regenerate, register, verify, deploy, and migrate in a fresh isolated installation.
