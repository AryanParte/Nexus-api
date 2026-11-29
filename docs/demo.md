# Gated release demo

The Phase 10 demo uses an independent Nexus installation and a fixed local Orders runner. It verifies a candidate Docker image with real Pact interactions before claiming a fenced deployment attempt. Only an observed healthy activation publishes versions. Docker access belongs to the host runner; Nexus has no Docker socket.

For a prepared two-to-three-minute product presentation, see [quick-demo.md](quick-demo.md). This runbook covers full setup, individual commands, and recovery.

## Start and repeat

Prerequisites: Docker/Compose v2 and Python 3.11+. The pinned host bootstrap currently supports macOS ARM64. Other hosts need equivalent toolchain setup; the complete host runner is not yet verified there.

```sh
python3 scripts/bootstrap-local.py
./scripts/demo.sh up
./scripts/demo.sh seed
./scripts/demo.sh scenario
./scripts/demo.sh status
```

The first build/download takes longer. Commands print JSON; build and verification logs stay in `work/demo/logs/`. Private credentials and atomic runner state live under ignored `work/demo/`. Keep that directory with its database; deleting ownership state does not authorize adopting existing containers or volumes.

| Component | URL |
| --- | --- |
| Demo Nexus interface | http://localhost:9180 |
| Active Orders v1 | http://localhost:18082/v1/orders/42 |
| Active Orders v2, after coexistence | http://localhost:18082/v2/orders/42 |
| Demo Grafana | http://localhost:3002/d/nexus-overview/nexus |
| Demo Prometheus | http://localhost:9092 |

The independent `nexus-demo` installation leaves the ordinary `nexus-local` workspace on port 9080 and its Phase 9 monitoring sandbox on 18081 untouched. `up` starts the control plane and monitoring; the provider is absent until a release succeeds. Grafana allows local anonymous viewing; its administrative password is randomly generated and kept private.

`seed` is repeatable: it registers one API, v1/v2 lines, three immutable specs, two consumers, and three required contract pins without duplicating resources or advancing the registry epoch on an exact repeat. It builds the provider once, records its immutable image ID, freezes compiled consumer artifacts and generated Pact files, and hashes their inventory. Source or artifact changes require explicit reset/reseed after resolving any pending activation. Recovery can still restore the stored image after source changes.

`scenario` performs:

1. Verify and activate v1. Both real Java clients make v1 requests.
2. Evaluate an unsafe v1 replacement that removes `totalCents`. Structural analysis and invoice Pact verification block it. The active v1 container and deployment pointer remain unchanged.
3. Mark invoice migration in progress; verify and activate an artifact retaining v1 while adding v2.
4. Execute the adapted invoice client against v2, then complete its verified migration. Fulfillment remains protected on v1.
5. Attempt a v1-only restore. It is blocked because it would omit supported v2.
6. Generate measured traffic through both clients. Store the scenario report in `work/demo/scenario.json`.

Repeat `seed` and `scenario` to check idempotency. A completed scenario validates the current runtime and sends more traffic; it does not repeat deployments. Per-step checkpoints assist resuming ordinary command failures. A crash between deployment success and a scenario checkpoint may require inspecting status/journals and continuing with individual commands. Do not delete runner intent to bypass recovery.

```sh
./scripts/demo.sh traffic --invoice-version v2 --rounds 40
```

Each round executes invoice plus fulfillment. Requests validate the real response and include a correlation ID. Grafana scrapes `orders-active` every five seconds; allow two scrapes for rate panels. Charts show request share, not unique consumers. Idle charts can show zero rate or undefined latency/share. The separate `monitor.sh traffic` sandbox offers controlled errors and delays; it does not mutate this active provider.

Inspect **Registry**, **Consumers**, and **Releases** in the demo interface. Compare the two v1 revisions to see findings, consumer impact, and migration guidance. Release details link to analysis and Pact reports. Attempt pages display durable transition journals. The interface reads stored deployment state; `demo.sh status` additionally inspects the current Docker/HTTP runtime.

## Individual commands and recovery

On a seeded workspace, use `release v1`, `release unsafe`, or `release coexist`. New decisions always run current checks. `release coexist --restore` re-evaluates a previously successful exact artifact against current consumer pins. `migrate` requires active v2 and passing real client requests before the backend retires the old invoice binding.

| Exit code | Meaning |
| --- | --- |
| 0 | Command completed; inspect its JSON result |
| 1 | Operational/validation error; no success inferred |
| 2 | Policy BLOCK; active provider retained |
| 3 | Activation observed unhealthy; reservation retained for recovery |
| 75 | Deliberate interruption after `begin`; reservation retained |

On the completed scenario, exercise these commands separately (the failure exits are expected):

```sh
./scripts/demo.sh release coexist --interrupt-after-begin
./scripts/demo.sh status
./scripts/demo.sh recover
./scripts/demo.sh release coexist --fail-activation
./scripts/demo.sh status
./scripts/demo.sh recover
```

The first fault stops the runner after the backend records ACTIVATING, before replacing the provider. The second actually starts and then stops the new provider, reports the unhealthy observation, and leaves RECOVERY_REQUIRED. Run recovery from a fresh process. It confirms/restores the exact previous image, configuration, and manifest before asking Nexus to release the reservation. For a failed first deployment it confirms provider absence. A Docker inspection failure is unknown state, never proof of absence.

If the success response was lost, recovery first reads the durable attempt and validates the confirmed active runtime; it does not roll back a successful deployment. The intent UUID is persisted before claim, and an exclusive local file lock prevents concurrent CLI writers. Reservations have no automatic expiry. Registry edits remain frozen while an activation/recovery is pending. Inspect logs and the journal if recovery fails; repair Docker/restore the required image and retry. There is no force-unlock command.

Replacement uses one fixed host port and has a short downtime window. This is not rolling or zero-downtime deployment. The runner supports only these fixed Orders profiles/consumers, not arbitrary Docker commands or uploaded executable code.

## Reset and verification

An explicit reset deletes only this owned demo's containers, volumes, and runner workspace. It retains Docker images and all other projects. Use it only when you intend to discard the demo history:

```sh
./scripts/demo.sh reset --confirm-reset nexus-demo
```

Run `./scripts/verify.sh` for full isolated acceptance: existing backend/SDK/interface/monitoring checks plus real activation, rejected replacement, actual CLI scenario/repeat, migration, gated restore, interruption/backend restart, failed activation, fresh-process recovery, measured version traffic, and browser evidence. Raw output lives in `work/evidence/phase11/<run>/`. Disposable runtimes are removed on completion; their reports describe observed historical checks, not a currently running deployment.

## Trust and limitations

The runner inspects Docker image ID, full environment/default command, read-only mounts, loopback binding, health, and the provider's declared routing manifest before admitting evidence and completing activation. Selected contracts execute against that exact candidate. The provider enforces fixed v1/coexist profiles; legacy routes and test delay/error controls are disabled for managed releases. The manifest links immutable specifications to fixed implemented routes, but is not a proof of every response conforming to the spec.

The private runner credential authenticates a trusted local caller. Nexus checks evidence consistency, current registry epoch, and required coverage; it cannot independently attest that Docker/Pact executed. A local credential holder or Docker/database owner remains trusted. There is no signed provenance, distributed runner coordination, arbitrary-provider support, automatic canary routing, or public hosting claim.

The final acceptance suite additionally proves that a proposed retirement is rejected while fulfillment is protected, a real ALLOW becomes unclaimable after a registry edit, and actual client traffic continues during a control-plane outage while new release attempts fail. The retirement probe is a policy evaluation only; no provider is stopped by that probe.
