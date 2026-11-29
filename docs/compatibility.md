# Compatibility analysis

Compare two immutable revisions of the same registered API using the management API. Comparisons may stay within a version line or compare lines for migration planning. Cross-API pairs are rejected. An analysis evaluates exactly the selected pair; it does not authorize deployment or automatically check every supported baseline.

```sh
curl --fail-with-body http://localhost:9080/api/v1/analyses \
  -H 'X-Nexus-Request: 1' -H 'Content-Type: application/json' \
  --data '{"baselineRevisionId":"BASELINE_UUID","candidateRevisionId":"CANDIDATE_UUID"}'
```

A synchronous request returns 201 and a Location header when an immutable terminal report has been stored. **201 means report creation, not compatibility success.** Inspect `status` and `structuralDecision`:

| Status | Structural decision | Meaning |
| --- | --- | --- |
| COMPLETE | ALLOW | No warning/error findings under the pinned structural policy |
| COMPLETE | BLOCK | At least one warning/error finding blocks structural acceptance |
| INVALID / UNSUPPORTED | ERROR | Inputs cannot be analyzed under the supported profile |
| ERROR | ERROR | Engine execution or output validation did not complete reliably |

Every report has `releaseAuthorized: false`. ALLOW does not mean contracts passed, consumers are safe, or a provider may be released. The release gate combines all required evidence; see [releases.md](releases.md). The registration API normally rejects invalid/unsupported specifications, but analysis independently checks them again rather than trusting stored input.

## Retrieval and history

- `GET /api/v1/analyses/{id}` returns the immutable report.
- `GET /api/v1/analyses/{id}/report` downloads the same report as JSON.
- `GET /api/v1/analyses/{id}/raw` downloads the exact complete native oasdiff changelog. If analysis did not complete, this returns 409 `RAW_REPORT_UNAVAILABLE`, not an empty successful array.
- `GET /api/v1/revisions/{baselineId}/analyses?limit=50&offset=0` lists attempts for a baseline, newest first. Limits are 1–100 and offsets 0–10000.

Each request creates a new attempt. There is no result cache or deduplication: a later attempt can capture different consumer registrations. Reports, including failed attempts, cannot be edited or deleted. No unfinished job is claimed after a process interruption; this MVP runs synchronously and persists only terminal results. Retry a request whose response was lost and consult history; a durable job queue/idempotency mechanism is deferred.

## Report contents

The report records selected revision/line IDs, original and normalized hashes, engine version, compatibility policy, normalization version, advice version, elapsed engine time, and completion time. A cross-line comparison is labeled `CROSS_LINE_MIGRATION`.

Normalized findings preserve native rule ID, level, explanation, method, and path. Severity is INFO/WARNING/ERROR; WARNING and ERROR are blocking under `nexus-conservative-v1`. Native JSON retains any extra location/context fields supplied by oasdiff. The platform does not invent schema pointers when the engine supplies only operation context. Findings refer to normalized analysis copies; stored original specifications remain unchanged.

Deterministic guidance covers removed endpoints/response fields, changed types/formats, newly required inputs, and enum changes. Unknown rules receive a conservative review/contract-testing suggestion. This is a starting point, not a generated or verified complete migration plan. Repeating identical inputs and policy produces the same normalized findings/advice/hashes; attempt IDs, timing, and consumer snapshots may differ.

## Consumer impact

Before engine execution, one database query snapshots ACTIVE and MIGRATING bindings on the baseline line, including binding ID/revision, consumer identity/name, and state. Current bindings cover the whole line, so impact is deliberately conservative:

- A completed report with any finding labels every protected baseline consumer `POTENTIALLY_AFFECTED`, including informational findings.
- A completed empty report labels them `NO_STRUCTURAL_FINDINGS`.
- An incomplete/errored analysis labels them `NOT_ASSESSED`.
- Contract verification is always `NOT_VERIFIED` in a structural analysis; inspect the separate Pact report for observed interaction results.

No label claims an observed application failure or successful runtime verification. Cross-line impact concerns consumers of the baseline line. Later registrations do not rewrite old reports; create a new analysis to refresh the snapshot. At most 1000 protected bindings are accepted per analysis; larger snapshots return 422 `IMPACT_LIMIT` without running the engine. Operation-level binding metadata is deferred. Contract evidence is implemented separately and is selected again by the release gate.

## Execution and limits

The pinned oasdiff 1.41.0 adapter validates both inputs and compares normalized copies. Deprecation does not waive compatibility. Remote references and unsupported constructs are rejected before invoking the engine; the engine also disables external references. Engine versions, exit status, JSON shape, severity values, subprocess timeouts, output limits, and temporary-file cleanup remain enforced by the verified adapter.

Two analysis requests may execute concurrently; excess requests return 503 `ANALYSIS_BUSY`. Upload validation has its own two-slot bound, so the server admits at most four concurrent adapter calls across these operations. No database transaction spans an engine process. Each subprocess has a ten-second deadline and a 2 MiB output cap; a complete comparison uses several subprocesses, so its total duration may exceed ten seconds. This is a local MVP, without an asynchronous queue or global request deadline.

Native output is persisted only after its full structure and severity values pass validation. Infrastructure failure messages are sanitized in the API; native successful findings remain available in the raw download. A database failure prevents report persistence and returns a failure, never a fabricated report ID or ALLOW.

## Verification

Run `python3 scripts/bootstrap-local.py` then `./scripts/verify-phase4.sh` with Docker running. The suite runs the original 30 engine/profile cases against the promoted production adapter, plus database-backed report integration tests. It covers breaking/unchanged comparisons, exact native JSON, deterministic findings, migrating consumers, immutable snapshots, unrelated/missing revision rejection, unavailable-engine evidence, persistence, malformed output, timeout, unknown severity, and unsupported/reference fixtures.

The disposable Compose scenario registers a real baseline and removed-endpoint candidate, registers a consumer, obtains BLOCK with potential impact and guidance, retrieves raw output, and recreates containers to verify the report survives. It then checks database outage/recovery and the existing browser shell. The functional interface provides comparison, report inspection, and JSON downloads; see [interface.md](interface.md). Use `./scripts/verify.sh` for current full acceptance.
