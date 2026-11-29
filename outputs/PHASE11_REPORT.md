# Nexus Phase 11 — final acceptance and repository handoff

Status: **complete**. All eleven MVP phases are complete. Phase 11 finalizes the local MVP, documents the actual implementation, and adds final acceptance checks. The user authorized a local commit; no new push or remote workflow run is part of this phase.

## Delivered

- A professional README with a real application screenshot, supported-feature matrix, architecture diagram, quickstart, repository map, links to developer guides, and explicit operating limits.
- Reconciled architecture, migration, SDK, contract, monitoring, and development documentation. The implemented provider uses `/v1/orders/{id}` and `/v2/orders/{id}`. V2 money is a decimal major-unit string plus currency, replacing the initial planning proposal's `amountMinor`. Structural impact remains conservative at the baseline-line level.
- A current `./scripts/verify.sh` entry point backed by a fresh `nexus-check-p11-*` installation, source hashes before/after verification, observed test counts, bounded comparison/resource measurements, and scoped cleanup.
- Additional real acceptance for failed first activation/recovery by absence, seed repetition after migration, protected retirement rejection, an API metadata edit invalidating a real ALLOW before claim, and actual consumer traffic while Nexus is stopped.
- A success-journal browser wait for its separate asynchronous response, matching the recovery-journal wait. No backend schema, management API, production UI, or generated SDK change is needed.
- A manual CI configuration for a dedicated trusted macOS ARM64 runner, invoking the same local bootstrap/verifier. Read-only repository permissions, pinned checkout, and no raw private artifact uploads. Local YAML syntax/dispatch/runner checks passed; remote CI is not claimed.
- Principal third-party component/license attribution. Original project redistribution licensing remains an owner decision. Historical reports are preserved; the roadmap and project state identify current completion rather than treating the initial plan as execution evidence.

## Verification

The canonical `./scripts/verify.sh` exited successfully for **`20261129T202651Z-aaece5`**, including final release-browser assertions and cleanup. This is one complete clean-data run against stable executable inputs, closing the combined-run limitation documented in Phase 10.

| Check | Observed result |
| --- | --- |
| Automated tests | **125 passed:** backend 73, SDK 6, consumers 11, provider 6, frontend 12, local helpers 17 |
| Browser checks | **25 passed:** health 7, management workflows 11, monitoring 3, release/migration 4 |
| JVM failures/errors/skips | Zero |
| SDK generation | All **57** Java sources identical across three clean generations and the compiled inventory |
| Build/configuration source identity | All **182** inventoried inputs unchanged from start to finish, including CI configuration |
| Real release acceptance | **16 recorded checks**, plus repeated completed scenario and four browser checks |
| Fresh state and persistence | New Compose/database volume; repeated seed before deployment and after migration; repeated scenario; retained identity/evidence through recreation |
| Final cleanup | PASS; no containers, volumes, or networks remain for the disposable Compose project; owned acceptance provider removed |
| Persistent installations | Demo runtime matches confirmed deployment, no pending intent/reservation; main Nexus and unrelated Relay resources preserved |

The suite exercises real structural/Pact blocking, failed-first-deployment recovery, interrupted/stopped replacement recovery, exact coexistence activation, invoice migration, retained fulfillment protection, blocked retirement, stale ALLOW rejection, gated restore, lost-success acknowledgement reconciliation, database/monitoring recovery, and **16 successful consumer requests while the control plane is stopped**. The controlled active-provider measurement observed exactly 24 requests per version before subsequent outage/repeat traffic. Policy edge cases and concurrent fencing are covered by PostgreSQL integration tests.

Comparison timing on an Apple M3 / 16 GiB host was **42.7 ms p50 / 260.3 ms p95 / 277.5 ms maximum**, with 20 measured sequential requests after three warmups and no errors. The provisional p95 target is two seconds. Fresh-volume startup with cached images/build inputs took 13.38 seconds; container recreation with retained data took 17.50 seconds. Two Docker working-set samples and 1.85 GiB of existing host caches are reported with their scope limits in [performance.md](../docs/performance.md). The normal/controlled provider workloads had zero unexpected responses; the 48 intentional errors in the controlled workload were observed correctly.

[PHASE11_EVIDENCE.json](PHASE11_EVIDENCE.json) records the complete outcome, exact artifacts/manifests, native contract results, source hashes, test counts, cleanup audit, and separate persistent-demo status. [PHASE11_MEASUREMENTS.json](PHASE11_MEASUREMENTS.json) preserves detailed timing/resource/provider samples. Nine real screenshots are in [phase11-screenshots](phase11-screenshots/); compatibility, blocked release, migrated consumer bindings, and both dashboard views were visually reviewed. Raw logs remain local under `work/evidence/phase11/20261129T202651Z-aaece5/`.

The repository documentation/link audit, CI YAML syntax/manual-runner check, and known-local-credential/private-build-output scan passed. Source inventory covers executable/build/configuration inputs; handoff documentation and public evidence were finalized after that run. No raw private runner workspace was copied into public evidence.

The first Phase 11 run, `20261129T202112Z-369e1d`, failed the newly added stale-decision test because the test created an **unbound consumer identity**, which correctly does not change release policy or advance its epoch. The test was corrected to edit API metadata and explicitly require an epoch increase before claiming the old decision. No production policy change was required. The failed run and its successful cleanup remain recorded locally and in the public evidence history; it is not relabeled as successful.

## Boundaries

Full host acceptance is verified only on macOS ARM64. Bootstrap needs network access for first downloads and Docker/Compose running; no paid infrastructure is needed. Timings use warm caches and small sequential fixtures. Docker memory samples do not establish process-lifetime peaks or minimum machine requirements.

The platform trusts its private runner credential and local Docker/database owners. It checks evidence consistency, not independent cryptographic proof of execution. The fixed Orders provider supports selected profiles and explicit v1/v2 routes. Protected retirement in the real acceptance flow is a policy-only blocked shutdown proposal; eligible retirement edge cases use PostgreSQL integration tests with synthetic trusted runtime observations. No actual empty provider is claimed.

Provider replacement reuses one port and has downtime. Arbitrary provider execution, generic same-line contract promotion, operation-level impact precision, cross-platform host verification, public authentication, tracing, canaries, signed provenance, and distributed scheduling remain optional future work. Interview walkthrough preparation is excluded.

## Handoff

```sh
python3 scripts/bootstrap-local.py
./scripts/verify.sh
./scripts/demo.sh up
./scripts/demo.sh seed
./scripts/demo.sh scenario
./scripts/demo.sh status
```

The persistent demo remains available at [localhost:9180](http://localhost:9180) with [Grafana on 3002](http://localhost:3002/d/nexus-overview/nexus). No additional implementation phase is required for this MVP. Current state and optional future boundaries are recorded in [PROJECT_STATE.md](PROJECT_STATE.md). This phase is committed locally under the user's authorization; it does not perform a new push or configure a remote runner.
