# Nexus — final MVP and portfolio results

**Complete.** The external review predated implemented Phases 9–11. Monitoring, automated provider activation/recovery, safe coexistence, consumer migration, SDK generation, and a manual GitHub Actions verifier were already present. This final pass preserved that architecture, reran full acceptance, and added the short product demo guide, consolidated quantitative evidence, and source-backed resume accomplishments.

## What changed

- [README](../README.md): additional functional screenshot, measured scope/results, and links to the short demo and accomplishments.
- [Two-to-three-minute demo](../docs/quick-demo.md): prepare real history, inspect BLOCK/Pact failure and SUCCEEDED activation, show migrated consumers, generate live traffic, and explain guarded restore. Build/download time is explicitly excluded.
- [Resume accomplishments](../docs/accomplishments.md): five proposed platform-engineering bullets with implementation, observed quantities, source/test links, and qualifications.
- This results document and [PORTFOLIO_EVIDENCE.json](PORTFOLIO_EVIDENCE.json): current full execution, test-class inventory, counting rules, measurements, and prepared-demo validation.
- Project handoff/authorization updated. No backend, provider, SDK, schema, production UI, or CI implementation changes were necessary. Existing [CI](../.github/workflows/ci.yml) calls the same validator; no duplicate pipeline was added.

## Actual verification

`./scripts/verify.sh` completed **PASS** in run **`20261129T210045Z-96d9c8`**, with a new disposable database, all 182 inventoried build/executable/configuration inputs unchanged, and successful cleanup. A separate resource audit found no remaining owned containers, networks, or volumes. Raw logs remain in `work/evidence/phase11/20261129T210045Z-96d9c8/`. Prior Phase 11 reports retain their original run results.

| Automated test type | Passed |
| --- | ---: |
| Compatibility/profile/subprocess safety | 30 |
| Backend configuration validation | 2 |
| PostgreSQL-backed foundation/registry/analysis/contracts/releases | 41 |
| SDK real-HTTP transport | 6 |
| Consumer clients exercised against Pact mocks | 5 |
| Consumer contract selection/inventory | 6 |
| Provider controller/domain | 2 |
| Provider telemetry/real HTTP | 4 |
| Frontend component/API behavior | 12 |
| Local launcher/runner/traffic helpers | 17 |
| **Total automated tests** | **125** |

All JVM XML reports have zero failures, errors, or skips. Browser drivers separately passed **25 checks**: health 7, management workflow 11, monitoring 3, release/migration 4. The actual release runner recorded **16 checks**, including recovery, migration, freshness, restores, and outages. These categories overlap end-to-end flows; do not add them into an inflated unit-test total.

The full verifier validates the canonical OpenAPI, builds frontend/JVM modules, regenerates the SDK three times, compares it with compiled sources, calls the real management API from the standalone SDK example, executes actual Pact provider verification, runs Chromium workflows, and performs fresh/recreated-container and outage tests.

## Demonstrated scope and counting rules

| Quantity | Verified meaning |
| --- | --- |
| **15 complete comparison fixtures** | Nine BLOCK and six ALLOW on valid specifications; a subset of the 30 compatibility/profile/safety test methods |
| **30 compatibility test methods** | Includes normalization, malformed/unsupported inputs, bounded references/output, engine errors/timeouts; not 30 distinct schema-evolution categories |
| **2 reference consumers** | invoice-worker and fulfillment-worker; invoice has separate v1/v2 client implementations and historical/current bindings |
| **2 API versions** | `/v1/orders/{id}` and `/v2/orders/{id}` coexist on the exact verified provider |
| **47 management operations** | Unique operationIds in the canonical OpenAPI; generated management SDK scope, not 47 independently integration-tested SDK calls |
| **57 generated Java source files** | Byte-identical across three clean generations and the compiled inventory |
| **4 incompatible scenario categories blocked** | Listed below; duplicate attempts of the same behavior do not increase this count |
| **4 successful activation attempts** | Two v1 activations, one v1/v2 coexistence activation, one gated coexistence restore; unique attempt IDs recorded in evidence |
| **1 verified consumer migration** | Old invoice v1 binding RETIRED, new invoice v2 ACTIVE, fulfillment v1 ACTIVE |

| Blocked scenario | Observed evidence |
| --- | --- |
| Removed required money field | Structural BLOCK; invoice Pact FAIL; fulfillment PASS; unsafe runner release preserves active container/slot |
| Unchanged spec, runtime money type changed | Structural ALLOW; invoice Pact FAIL; release BLOCK |
| V1-only restore after v2 publication | BLOCK for omitting a supported version |
| Retirement while consumers remain protected | Policy-only shutdown proposal BLOCKED; no runtime or slot change; no empty provider activation claimed |

The stale-decision check is an additional freshness safeguard, not a fifth schema-incompatibility category. An API metadata edit advances the epoch; the old real ALLOW receives STALE_DECISION and acquires no reservation. Interrupted/stopped deployments recover in fresh processes, failed-first-deployment recovery confirms absence, and lost-success acknowledgement preserves the confirmed provider. **16 requests** from both real Java clients succeed with Nexus stopped; new release execution fails during that outage.

## Measured workloads

Host: **Apple M3, 8 logical CPUs, 16 GiB RAM, macOS ARM64**. Docker allocation: 8 CPUs / 7.75 GiB. Other local stacks and occasional demo traffic shared this developer workstation. This is not an isolated load benchmark.

| Workload | Conditions | p50 | p95 | Maximum | Errors |
| --- | --- | ---: | ---: | ---: | --- |
| Compatibility HTTP analysis | Removed-path Orders fixture; 3 warmups + 20 measured; one worker; 100 ms pause | 97.9 ms | 230.3 ms | 282.9 ms | 0 |
| Normal provider sandbox | 100 requests; 4 workers; no pause | 29.2 ms | 145.2 ms | 206.9 ms | 0 |
| Controlled provider sandbox | 240 requests; 4 workers; 400 ms worker pause; 48 delayed calls | 8.6 ms | 140.0 ms | 256.3 ms | 48 intentional HTTP errors; 0 unexpected responses |

The normal burst lasted 1.146 seconds; the controlled run lasted 26.673 seconds. Controlled delay is 120 ms; its 48 intentional errors are **20% of that defined workload**, not a production reliability statistic. Provider counters observed exactly **24 requests per version** during the activated-provider measurement before subsequent outage/repeat traffic.

The small-fixture comparison p95 met the provisional 2,000 ms target; no before/after performance improvement is claimed. Cached build/fresh-volume startup took 32.32 seconds; retained-volume container recreation took 12.96 seconds. 2 Docker working-set samples and existing cache sizes are recorded; these do not establish lifetime memory peaks or minimum hardware requirements. Five-second scrapes and two-minute rate windows explain idle/undefined dashboard values. See [performance methodology](../docs/performance.md).

## Prepared demo and repository checks

The persistent demo's completed scenario repeated as ALREADY_COMPLETE, the 40-round traffic command completed **80 real requests**, and status confirmed the running provider with no pending intent. That traffic command took 14.4 seconds in the rehearsal; the two-to-three-minute guide is a presentation agenda, not a measured cold-start duration. All four existing provider dashboard queries returned finite v1/v2 values, including nonzero live request rates. An initial ad hoc probe omitted the dashboard's existing v1/v2 filter and included a zero-valued legacy series; correcting the probe required no application or dashboard change.

The guide's stored decision/attempt links and both live response formats were checked against the prepared installation. Existing Phase 11 screenshots remain real historical captures of unchanged application screens. All local link targets in 21 current documentation files passed the audit. CI YAML/shared-command wiring, known-secret checks, generated/private artifact exclusions, and whitespace checks also passed before publication. The known-secret/artifact scan additionally covered both previously unpublished commits. Main Nexus, the demo, and unrelated Relay resources are preserved.

## CI, publication, and limits

Local verification is complete. **Remote CI was not run.** The existing workflow is manual (`workflow_dispatch`) and requires a trusted self-hosted macOS ARM64 runner with Docker. It is not configured to run automatically on push, and no hosted-runner result or badge is claimed. This is a documented CI portability/automation limit, not an unexecuted test counted as passed.

The user's explicit clarification authorizes committing and pushing this completed snapshot to AryanParte/Nexus-api. No pull request, new branch, cloud deployment, runner provisioning, or additional platform service is part of this pass.

Remaining limits: fixed Orders runner, restricted OpenAPI profile, selected Pact interactions, conservative line-level impact, trusted local credential/Docker/database owners, global epoch/freeze, no public authentication or independent signed execution proof, and downtime during fixed-port replacement. Full host acceptance is macOS ARM64. Original-code redistribution licensing remains an owner decision. No mandatory MVP implementation work remains; optional expansion is deferred.
