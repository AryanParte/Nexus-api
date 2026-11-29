# Nexus Phase 10 — gated release, coexistence, and recovery

Phase 10 is complete. The fixed host runner verifies an isolated Orders artifact, gates its release through Nexus, inspects actual activation, and supports explicit recovery. The reproducible scenario protects downstream consumers while invoice migrates to v2 and fulfillment continues on v1.

## Delivered

- `demo.sh up`, `seed`, `scenario`, `status`, `release`, `traffic`, `migrate`, `recover`, and explicitly scoped `reset` commands. The dedicated `nexus-demo` installation preserves `nexus-local` and unrelated Docker projects.
- Frozen provider image ID and hashed consumer binaries/dependencies/Pact inventory. Fixed v1/unsafe/coexist behavior configurations are bound to exact version manifests. No arbitrary deployment target or uploaded executable is supported.
- Real structural comparisons against every published baseline and Pact verification of the current pinned ACTIVE/MIGRATING contracts. Complete nonzero interaction coverage and unchanged registry epoch are required before trusted admission. An unsafe v1 candidate is blocked without replacing its active container.
- Durable local intent stored before claim; backend fences and a local writer lock; actual image/environment/command/read-only/loopback/HTTP identity checks; observed success, failure, and explicit recovery. A lost success acknowledgement reconciles the confirmed deployment instead of rolling it back.
- Fixed provider route profiles, with legacy routes and synthetic delay/error controls disabled in managed releases. The coexistence profile preserves v1 and adds v2.
- A real adapted Java invoice client using decimal-string money and BigDecimal, version-specific generated Pacts, and bounded traffic through independently compiled clients. Target traffic and backend evidence checks precede retiring the old invoice binding.
- A separate provisioned active-provider dashboard and exact measured version counters. Percentage axes are bounded to 0–100%. The interface distinguishes historical retired contract pins from currently protected expectations.
- [Demo runbook](../docs/demo.md), [migration guide](../docs/migration.md), architecture updates, and a current full verification command. No schema migration, management API payload change, or generated SDK change was needed.

## Verification

Verification combines full runs and a focused browser rerun. The initial full run `20261129T030331Z-ccf6e3` passed. After correcting dashboard percentage scales and retired-contract labels, run **`20261129T031137Z-aef069`** passed all automated tests, the 21 core browser checks, and real release/recovery checks, then hit a timing race in the journal browser assertion. The test now waits for actual journal entries from their separate HTTP request. All four release browser checks passed again against the persistent demo using the exact tested Nexus image. The original failure remains in the evidence history; it is not reported as a clean full-run exit.

The completed checks cover:

- **125 automated tests:** 73 backend, six SDK, eleven consumer, six provider, twelve frontend, and seventeen local-helper tests. JVM reports contain zero failures, errors, or skips.
- **25 browser checks:** seven health, eleven management workflow, three monitoring, and four release/migration/dashboard checks.
- All 57 generated Java SDK sources match three clean generations and the compiled inventory. Real SDK HTTP usage and the retained positive/negative Pact workflows pass.
- Initial seed is idempotent; real v1 activation disables undeclared v2 and legacy routes. The unsafe candidate leaves the container and deployment slot unchanged.
- Migration is refused before the target is active. The actual CLI scenario activates coexistence, moves invoice to v2, retains fulfillment on v1, blocks a v1-only restore, and succeeds again as an idempotent completed scenario.
- Interrupted activation survives control-plane restart with its reservation intact. Recovery in a fresh CLI process confirms the previous artifact. An actually stopped new provider yields RECOVERY_REQUIRED; fresh recovery restores a healthy previous provider. Lost-success-response reconciliation retains the confirmed container.
- Restore checks current consumer selection: v1-only BLOCK, previously successful coexistence SUCCEEDED with fresh evidence. Both versions produce exactly 24 requests in the measured post-restore workload before repeat-scenario traffic.
- Confirmed active deployment survives control-plane restart. Existing monitoring outage/recovery, database outage/recovery, persistent installation/reports, runtime boundaries, and browser failure paths still pass.
- Six release screenshots were captured from real data; blocked reasons, migrated dependencies, recovery/success journals, and the live dashboard were reviewed. Only owned disposable containers/volumes were removed.

An additional persistent run exercises the documented commands on the standard ports. It first fails an initial deployment and recovers by confirming provider absence. The normal scenario then passes, repeated seed preserves the registry epoch, repeated scenario preserves the active container, and real consumer requests produce **60 v1 + 60 v2** observations. Its healthy provider remains running with no pending intent or held reservation. This is distinct from the fully disposed acceptance installation.

See [PHASE10_EVIDENCE.json](PHASE10_EVIDENCE.json) for exact attempts, decisions, manifests, native contract outcomes, source hashes, runtime observations, counts, browser reports, and persistent-demo state. All inventoried product sources match the first successful full run except the two dashboard files, Consumers.tsx, and the release browser driver; those changes are covered by the later checks. Raw logs remain under ignored `work/evidence/phase10/20261129T031137Z-aef069/`; screenshots live in [phase10-screenshots](phase10-screenshots/).

## Use

```sh
python3 scripts/bootstrap-local.py
./scripts/demo.sh up
./scripts/demo.sh seed
./scripts/demo.sh scenario
./scripts/demo.sh status
./scripts/verify-phase10.sh
```

Persistent demo: [Nexus](http://localhost:9180), [Grafana](http://localhost:3002/d/nexus-overview/nexus), provider port 18082, Prometheus port 9092. Main Nexus on 9080 and its Phase 9 sandbox remain independent. Additional `demo.sh traffic` calls repopulate rate panels after idle periods.

## Boundaries and next work

This is a trusted single-developer runner, not signed execution attestation or a general deployment platform. The declared manifest identifies fixed implemented routes; Pact verifies selected interactions, not all possible behavior. The backend authenticates and validates local evidence, but a credential/Docker/database owner remains trusted.

Replacing one fixed host port has downtime. There is no automatic reservation expiry, force-unlock, distributed runner, canary gateway, arbitrary consumer/provider plugin system, or general same-line contract promotion. Source changes require reset/reseed after recovery; recovery itself uses preserved descriptors/images. Full host-runner acceptance is currently macOS ARM64.

Phase 11 remains unstarted: final product acceptance/documentation audit and publication packaging. Interview walkthrough work remains excluded. The requested local commit includes the completed Phase 9 and Phase 10 changes; no new remote push was requested or performed.
