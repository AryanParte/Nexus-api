# Orders consumers and Pact verifier

InvoiceClient formats money from totalCents/currency; FulfillmentClient derives a dispatch instruction from id/status. Both use OrdersTransport for real HTTP calls. Consumer tests generate local Pact V3 contracts by exercising these handwritten clients.

This module deliberately manages Pact 4.6.15, JUnit 5.12.2, and Jackson separately from Spring Boot. Run `./scripts/mvn-local.sh -f examples/consumers/pom.xml clean test` from the repository root. Contracts appear in `target/pacts/`.

Provider verification uses the `provider-verify` profile with consumer tests skipped, an exact local contract folder, a loopback provider endpoint, and explicit provider identity. Prefer `scripts/pact_runner.py` or the complete `scripts/verify-phase5.sh` workflow: they derive the image/configuration identity, check exact outcomes, register the evidence, and clean their containers.

The fixed reference selection requires both invoice-worker and fulfillment-worker for OrdersProvider. Missing, empty, duplicate, wrong-provider, or incomplete selections fail. Verification only tests selected interactions, not every consumer behavior. See `docs/contracts.md` for scope and trust boundaries. No Pact files or verification results are published.
