# Using the Nexus interface

The local React interface is served by the backend at http://localhost:9080. All registry, analysis, contract, and release data comes from the management API. There are no simulated metrics, external fonts, hosted integrations, or runner credentials in browser code.

Navigation uses URL fragments, so detail pages can be bookmarked or reloaded without a server-side SPA fallback. The six areas are Overview, API registry, Compatibility, Consumers, Releases, and Monitoring.

## Register and compare an API

1. Open **API registry** and register a name, owner, and optional description. Names use lowercase letters, digits, and hyphens.
2. On the API detail page, add a version line such as `v1`. New lines start as DRAFT.
3. Supply a revision label and upload or paste a self-contained OpenAPI JSON/YAML document. Supported schema constructs are described in [compatibility.md](compatibility.md). The entire encoded request must fit within 1 MiB.
4. Upload a proposed revision with a new label. Original bytes, hashes, and identities are immutable. Download links retrieve the exact registered specification.
5. Open **Compatibility**, select the API, baseline version/revision, and candidate version/revision, then compare them. Comparing different lines is migration evidence; it does not authorize replacing the old line.

A report separates the stored analysis status, structural outcome, findings, potential downstream impact, and migration guidance. Filter blocking or informational findings; export the full JSON report or download native findings. A COMPLETE/BLOCK report is a valid completed analysis, not a network error. ERROR/INVALID/UNSUPPORTED outcomes are not passes.

Downstream impact is a dated snapshot of registered baseline consumers. It is not live adoption telemetry or proof that an application failed. Pact verification is shown separately. No structural report alone authorizes a release.

## Protect consumers

Register applications in **Consumers**, select an API/version line, and bind a consumer to it. Select a binding to inspect its contracts and lifecycle.

Upload the consumer's generated Pact V3 JSON and immutable build SHA-256. Registration alone does not select an expectation. Choose the required contract and explicitly acknowledge that the pin cannot be replaced in place. The backend checks the current binding revision and preserves established expectations. Failed requests retain the form and show the safe server problem and request ID.

**Mark migrating** keeps the old binding protected. Completion requires evidence for a target binding in a confirmed active deployment and remains a trusted runner action. The browser cannot drop old expectations by retiring a binding directly.

Provider verification history appears for the selected line. Open a report to inspect exact provider image/configuration, executed interaction counts, per-consumer interaction outcomes, selected contract identities, and binding revisions. PASS describes only the selected interactions. The release gate independently checks current trust, full selection, artifact/manifest identity, and freshness. Existing verification records can be inspected and exported; the browser does not fabricate verification evidence or execute Pact.

## Inspect and evaluate releases

**Releases** shows the confirmed active attempt, any held reservation, persisted decision history, and deployment attempts. These are separate states: an ALLOW decision is eligibility at evaluation time; SUCCEEDED is a recorded completed attempt. The read-only journal shows transitions and their timestamps. An interrupted activation continues to require explicit runner recovery.

Expand **Evaluate a release candidate** and enter the exact provider image ID and behavior-configuration hash. Add every served line/revision in the provider manifest. For each surface:

- Choose an analysis baseline to browse its persisted comparisons, then select the appropriate analysis. You can change the baseline and retain selections for other required baselines.
- A new draft line requires a self-comparison; a supported line requires all published baselines. Failed, duplicate, unrelated, missing, or outdated selections block.
- Select the complete consumer verification report for that line. The gate checks that it is trusted, current, complete, and bound to this exact artifact/configuration/full manifest. A stored PASS badge alone is insufficient.

Add explicit retirements only when intentionally removing a supported line with no protected consumers. Retirements are permanent in the MVP. The restore action also requires a previously successful exact artifact and fresh current checks. There is no force-release override.

The decision page explains blocking reason codes in plain language and links selected analyses and verification reports. It exposes the full served manifest, artifact/policy identity, registry epoch, optional raw required-check snapshot, and JSON export. **Check current state** refreshes the deployment slot. If the registry epoch changed, the view explicitly marks evidence as potentially stale. Matching epochs are not a promise that a future runner claim will succeed; the runner also checks current policy versions and reservation ownership.

**Re-evaluate same candidate** requests a new decision using the same evidence. It does not rerun Pact or refresh stale verification attestations. Run the local verifier when new evidence is needed. Evaluating a release never deploys a provider. Activation, rollback/recovery, and completed consumer migration are outside the browser's authority; see [releases.md](releases.md).

## Conflicts, errors, and limits

Registry writes may invalidate earlier release evidence. A held deployment reservation freezes registry changes. API metadata editing, deprecation, contract pinning, and migration start use the revisions displayed when their form was loaded. A concurrent edit receives HTTP 409 instead of overwriting newer data. Refresh the relevant view and review the current values before resubmitting; the UI does not silently retry mutations.

Management requests have a 60-second deadline, with cancellation for obsolete reads. An old response cannot replace a newly selected resource. A network failure or timeout does not prove a mutation was rejected; refresh first. The release-candidate form preserves a decision UUID for exact retries of unchanged inputs. Input edits generate a new evaluation identity. Unsaved forms are not persisted across navigation/reload.

The health overview retains its eight-second live check and explicit retry. Invalid/unhealthy system responses never become connected state. Other views show loading, empty, safe problem details, and refresh controls. Server text is rendered as React text, never injected HTML.

Collections load bounded 100-item API pages up to the backend's supported offset ceiling. Exceeding that ceiling produces an explicit error instead of silently truncating selector choices. The application is intended for a small local registry; virtualized large-catalog browsing is deferred. Lists are not transactionally consistent snapshots under concurrent writes, so the server remains authoritative for every mutation and policy decision.

Deprecation is available for ACTIVE lines and preserves all support checks. Draft lines have no deprecate action. Retired lines have no upload control. The Monitoring view links to provisioned local Grafana and explains the sandbox and no-traffic semantics; see [monitoring.md](monitoring.md). There is no browser deployment button or hidden runner-token storage.

## Reproduce the browser checks

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase9.sh
```

The full verifier uses its own disposable local stack. In addition to prior backend/SDK/Pact/health checks, it runs the UI through registration, upload, contract pinning, migration start, comparison, filters, JSON exports, a blocked release, concurrent edits, stale evidence, keyboard navigation, and mobile layout. It also inspects a real wrong-type Pact failure and injects a controlled registry 503 to verify explicit recovery. Browser requests are confined to the local origin and checked for accidental runner headers.

Evidence includes screenshots of the actual working registry, consumer, comparison, release-decision, verification, and mobile views. See `outputs/PHASE8_REPORT.md` for the verified run and observed results. These screenshots use disposable test data; the main workspace is not automatically seeded.
