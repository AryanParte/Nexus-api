# Nexus MVP acceptance

This is the final acceptance map for the implemented local MVP. Run `./scripts/verify.sh` from the repository root after the pinned bootstrap, with Docker running. Phase 11 run `20261129T202651Z-aaece5` passed the full suite, including cleanup; [the final report](PHASE11_REPORT.md) records observed evidence for the checks below. The later [portfolio rerun](PORTFOLIO_RESULTS.md) also passed the complete suite and records current quantitative results. Earlier phase reports remain historical evidence.

The acceptance scope uses explicit `/v1/orders/{id}` and `/v2/orders/{id}` routes. The original mount-prefix and `amountMinor` proposal was superseded by the implemented fixed profiles: v1 returns integer `totalCents`, while v2 returns a decimal **major-unit string** in `total.amount` and `total.currency`. Nexus management endpoints use `/api/v1`. This decision is documented in [architecture](ARCHITECTURE.md) and the [migration guide](../docs/migration.md).

## Real release sequence

| Requirement | Executable evidence |
| --- | --- |
| Start with fresh persistent storage | Each full run creates a new uniquely named Compose project/volume and checks installation identity/schema |
| Real v1 consumers | Consumer Pact tests call actual Java clients and assert domain results; `release_check` activates v1 and runs 40 real requests |
| Breaking field removal | Unsafe v1 spec and `removed-money` runtime produce structural BLOCK and invoice FAIL; fulfillment PASS is retained in native evidence |
| Explain exposure separately from failure | Analysis snapshots both baseline-line consumers conservatively; the separate Pact report gives per-interaction outcomes |
| Refuse unsafe release | `unsafe-release-leaves-v1-untouched` verifies unchanged active container and deployment slot; CLI exits 2 for BLOCK |
| Migration guidance | Deterministic guidance in analyses/UI plus authored before/after response, client mapping, URL, commands, and validation in migration.md |
| Retain v1 while adding v2 | The actual CLI scenario verifies both surfaces against one exact image/configuration/full manifest before observed activation |
| Migrate invoice only | Actual adapted-client requests precede retiring the old invoice binding; v2 invoice and v1 fulfillment remain ACTIVE |
| Separate adoption and usage | UI shows registered binding state; Prometheus counts actual version requests; request share is not unique-consumer adoption |
| Protect retirement | A public policy-only shutdown proposal is BLOCKED with `PROTECTED_CONSUMERS` for v1; runtime/slot stay unchanged |
| Gate restores | V1-only restore is blocked for omitting supported v2; coexistence restore obtains fresh current evidence and succeeds |
| Reproducibility | Exact seed repeated before deployment and again after migration without epoch change; completed CLI scenario repeats without redeployment |

The retirement test evaluates a proposed removal; it does not claim to verify or activate an empty provider. The separate PostgreSQL integration tests cover eligible retirement after all protected bindings are gone. No interview walkthrough is part of acceptance.

## Failure, freshness, and resilience

| Requirement | Executable evidence |
| --- | --- |
| Spec and runtime can diverge | Legacy real `pact_runner` wrong-type mode: structural ALLOW, invoice FAIL, fulfillment PASS, release BLOCK |
| Registry edits invalidate evidence | `registry-edit-invalidates-real-allow-before-claim` prepares a real ALLOW, edits the registry, receives STALE_DECISION, and acquires no reservation |
| Required evidence cannot disappear | Contract selection tests and real empty/missing-selection verifier failures; ReleaseIntegrationTest covers missing/failed/untrusted/changed-artifact selections |
| Concurrent claims and fencing | PostgreSQL-backed `exactlyOneConcurrentClaimWinsAndFenceProtectsTransitions` |
| Failed first deployment | Actually stopped provider gives RECOVERY_REQUIRED; a fresh process recovers by confirming absence |
| Interrupted replacement | Reservation/journal survive backend restart; fresh-process recovery confirms the previous artifact |
| Unhealthy replacement | Actually stopped new container remains unconfirmed; recovery restores the known previous image/configuration |
| Lost success acknowledgement | A pending local intent for a real completed attempt is reconciled without changing the confirmed container |
| Control plane independence | Stop the actual Nexus app; new release fails, while both real consumer clients complete 16 requests to the unchanged provider |
| Monitoring independence | Stop Prometheus/Grafana; provider traffic and Nexus reads remain available; monitoring recovers |
| Database recovery | Readiness/system return 503 while liveness remains 200; restart DB and recover without restarting the application |
| Durable history | Container recreation preserves installation/specs/analyses/contracts/decisions; active deployment survives control-plane restart |

Policy edge cases use database integration tests with synthetic trusted observations; the reference release scenarios use actual Docker and HTTP observations. These are distinguished in the phase reports. No removed acceptance container is represented as a currently active deployment.

## Compatibility profile

The 30 cases in [OasdiffEngineTest](../backend/src/test/java/dev/nexus/specification/OasdiffEngineTest.java) run the production adapter. [AnalysisIntegrationTest](../backend/src/test/java/dev/nexus/AnalysisIntegrationTest.java) adds persisted reports, consumer snapshots, HTTP behavior, and metrics.

| Case | Expected/checked behavior |
| --- | --- |
| Identical JSON/YAML; OpenAPI 3.0.3/3.0.4 | COMPLETE/ALLOW; deterministic normalized hashes/findings |
| Added endpoint or optional request parameter | Nonblocking under the pinned policy |
| Removed operation or required response field through internal reference | BLOCK with native rule and operation/field context |
| Removed optional response field | Visible informational finding; structural ALLOW under the pinned engine; consumer failure can still block release |
| Newly required query/body field; incompatible response type | BLOCK |
| Narrower request enum; wider response enum | Directional BLOCK cases |
| Deprecated supported endpoint/property removal | Still BLOCK; deprecation does not waive protection |
| Sunset/stability bypass; ordinary property named deprecated | Unsupported bypass rejected; ordinary payload property/example preserved |
| Unknown consumer-operation mapping | Deliberate conservative baseline-line snapshot, not fabricated operation-level precision |
| Invalid YAML/encoding/duplicate keys/OpenAPI | Explicit invalid result |
| Unsupported dialect/composition/recursion; unresolved/internal expansion/deep reference chains | Explicit rejection under bounded profile |
| HTTP/file/relative external reference | Rejected without fetching or invoking engine on the unsafe input |
| Oversized input, alias/depth abuse, stdout flood | Bounded rejection/termination and cleanup |
| Engine crash, bad JSON, unknown severity/version, timeout | ERROR; never an empty successful analysis |

This is a supported profile, not exhaustive OpenAPI conformance or compatibility coverage. Generic operation-level binding attribution and unsupported schema constructs remain deferred.

## Interface, SDK, and local boundary

- The production React UI is driven through registration/upload, comparison/advice/export, consumer pins/migration start, blocked/stale release inspection, actual Pact failure, conflict preservation, keyboard navigation, mobile layout, and HTTP-error recovery.
- Four release-browser checks inspect real blocked reasons, migrated bindings/historical pins, recovery/success journals, and Grafana. Journal assertions wait for their separate asynchronous responses.
- The generated Java SDK regenerates identically across three clean generations, matches the compiled inventory, and is used by a separate real HTTP application. Transport tests cover deadlines, safe errors, unknown fields/enums, fixed-length Unicode requests, and authority/path-scoped runner credentials with redirects disabled.
- Foundation/runtime checks cover exact browser origins and mutation headers, bounded input, non-root/read-only app runtime, internal PostgreSQL, and absence of a Docker socket. No token is available to browser code. The local runner and machine owner remain trusted; there is no public-hosting security claim.

## Measurements and packaging

The full run records a bounded warm comparison workload separately from the real provider workload. Reports include request counts, concurrency, duration, p50/p95, errors, host/Docker resources, sampled container memory, local cache disk use, Compose build/start timing, and five-second scrape/two-minute rate-window semantics. Memory is sampled during the workload, not an asserted process-lifetime peak. Initial network downloads are excluded from cached-start measurements. See [performance.md](../docs/performance.md) for measured values and limits.

The repository includes the backend/UI, canonical OpenAPI and examples, real Pact clients, generated SDK workflow, monitoring configs, release/recovery CLI, README/screenshot/architecture, migration and API/SDK/development guides, [third-party notices](../THIRD_PARTY_NOTICES.md), and current project state. The manual CI workflow invokes the same local verifier on a matching trusted runner; remote execution is not claimed. Private credentials and generated build output stay ignored and are scanned before the authorized local commit.

Source publication is owner-controlled. The Phase 11 authorization covered a local commit; the later portfolio-readiness clarification explicitly authorizes committing and pushing the completed snapshot. Selection of a redistribution license for original project code remains an owner decision. Optional future work is documented explicitly instead of counted as incomplete MVP functionality.
