# Orders consumers and Pact verifier

InvoiceClient formats money from totalCents/currency; FulfillmentClient derives a dispatch instruction from id/status. Both use OrdersTransport for real HTTP calls. Consumer tests generate local Pact V3 contracts by exercising these handwritten clients.

This module deliberately manages Pact 4.6.15, JUnit 5.12.2, and Jackson separately from Spring Boot. Run `./scripts/mvn-local.sh -f examples/consumers/pom.xml clean test` from the repository root. Legacy contracts appear in `target/pacts/`; explicit version tests emit two v1 contracts in `target/pacts-v1/` and the adapted invoice contract in `target/pacts-v2/`. Package/verify also copies runtime dependencies for the standalone traffic command.

Provider verification uses the `provider-verify` profile with consumer tests skipped, an exact local contract folder, a loopback provider endpoint, and explicit provider identity. Prefer `scripts/pact_runner.py` or the complete `scripts/verify-phase5.sh` workflow: they derive the image/configuration identity, check exact outcomes, register the evidence, and clean their containers.

The legacy reference selection requires both invoice-worker and fulfillment-worker for OrdersProvider. The release runner supplies an explicit nonempty subset through `pact.required.consumers` for each version, so v2 and post-migration v1 can each verify their exact current consumer. Extra or unknown consumers are rejected. Missing, empty, duplicate, wrong-provider, or incomplete selections fail. Verification only tests selected interactions, not every consumer behavior. See `docs/contracts.md` for scope and trust boundaries. No Pact files or verification results are published.

`InvoiceV2Client` uses decimal-string money with BigDecimal. `ConsumerTraffic` executes real invoice (v1 or v2) and fulfillment (v1) calls against the gate-controlled provider; invoke it through `scripts/demo.sh traffic` to use frozen artifacts and validate active identity. See [migration guide](../../docs/migration.md).
