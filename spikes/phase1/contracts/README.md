# Phase 1 consumer contracts

This isolated Maven module proves real consumer-driven Pact testing on the selected Java toolchain. It has no Spring dependencies or Boot BOM. It does not implement the Nexus registry or release gate.

## What is exercised

`InvoiceClient` fetches `GET /orders/42`, requires integer `totalCents` and a nonempty currency, and produces `USD 12.99`. `FulfillmentClient` reads the same operation but uses only the ID and status. Their consumer tests invoke the actual clients against Pact's mock provider and assert the resulting domain values. Those tests generate two V3 Pact files; the files are not derived from OpenAPI.

The standalone JUnit verifier loads these local files and calls the real Spring HTTP provider. A narrow inventory guard requires exactly the invoice and fulfillment contracts, each containing interactions. Missing folders, empty selections, missing consumers, and zero-interaction contracts cannot produce a successful result. Verification also checks that every selected interaction ran.

## Verified versions

| Component | Pin |
| --- | --- |
| Java | Temurin 25.0.5.1+2 LTS, macOS ARM64 |
| Pact JVM consumer/provider JUnit adapters | 4.6.15 |
| JUnit BOM | 5.12.2 |
| Jackson BOM | 2.18.9 |
| Surefire and Failsafe | 3.5.3 |
| Maven compiler plugin | 3.14.0 |
| SLF4J simple test logger | 1.7.36 |

Keep this module's dependency management independent of Boot's JUnit selection. Pact telemetry is disabled through both system properties and environment variables. Broker publication is not configured.

## Run from the workspace root

Generate the contracts and run the guard tests:

```bash
scripts/mvn-phase1.sh -f spikes/phase1/contracts/pom.xml clean test
```

Start the Phase 1 provider on an available loopback port as described in its README. Then verify the existing generated contracts without rerunning their consumer tests:

```bash
NEXUS_PROVIDER_SHA="$(shasum -a 256 spikes/phase1/provider/target/provider-0.1.0-SNAPSHOT.jar | awk '{print $1}')"
scripts/mvn-phase1.sh -f spikes/phase1/contracts/pom.xml \
  -Pprovider-verify verify -DskipConsumerTests=true \
  -Dprovider.url=http://127.0.0.1:28081 \
  "-Dprovider.identity=$NEXUS_PROVIDER_SHA" \
  "-Dverification.evidence=$PWD/spikes/phase1/contracts/target/verification-positive.json"
```

`skipConsumerTests` applies only to Surefire; it does not skip Failsafe provider verification. The default contract folder is this module's `target/pacts`. An absolute `-Dpact.verification.dir=...` can select a different local folder. The provider URL is restricted to `http://127.0.0.1:<port>` without credentials, query, fragment, or a non-root path.

To exercise the deliberate regression, start a second copy of the same provider jar with `--nexus.spike.broken=true` on another port. Invoke the verifier with that port and a separate evidence filename. Maven must exit nonzero, invoice verification must fail, and fulfillment verification must pass. A generic build failure alone is not sufficient evidence of the intended regression; inspect the structured outcomes.

## Observed results

Verified on November 28, 2026:

| Run | Result |
| --- | --- |
| Consumer/domain tests and inventory guard tests | 7 tests pass: 2 consumer tests and 5 selection tests |
| Real normal Spring provider | 2 interactions pass; Maven exit 0 |
| Real provider returning `totalCents` as a string | Invoice fails at `$.totalCents`; fulfillment passes; Maven exit 1 |
| Empty contract directory | Zero interactions, evidence `FAIL`, Maven exit 1 |
| Missing contract directory | Zero interactions, evidence `FAIL`, Maven exit 1 |

The positive and negative runs used the same contract files and `-DskipConsumerTests=true`. Intermediate evidence is in `target/verification-{positive,negative,empty,missing}.json`; logs are in `target/provider-*.log`. These files are generated and removed by `clean`. The workspace verification runner creates the durable combined run summary.

## Evidence and limits

Each evidence JSON records the caller-supplied provider identity, target URL, Java/Pact/JUnit versions, contract filenames and SHA-256 values, selected/executed/passed interaction counts, and per-consumer outcomes. Failed outcomes include `failureType` and, when available, `failureMessage` capped at 4096 characters. The fixed local fixtures contain no secrets; this diagnostic supports checking the specific expected mismatch rather than accepting any failed build. The aggregate result is `PASS` only when the required selection is nonempty, every selected interaction ran, and all passed. Startup/selection failure produces `FAIL`, not an empty successful verification.

Provider identity is reported by the local caller, not independently attested. Binding it to an immutable image, behavior configuration, supported baselines, and a transactional release decision belongs to the later release-policy chunk. Pact protects only the tested interactions; the passing fulfillment contract is not a claim about all possible fulfillment behavior.

The provider is deterministic and stateless, so its `order 42 exists` provider-state handler requires no state mutation endpoint. The fixed two-consumer inventory is sufficient for this integration proof; selecting registered consumers dynamically is later platform work.

See the official [Pact JVM provider guide](https://docs.pact.io/implementation_guides/jvm/provider/junit5) and [consumer-driven testing explanation](https://docs.pact.io/getting_started/how_pact_works).
