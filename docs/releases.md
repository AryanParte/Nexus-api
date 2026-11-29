# Release policy and recovery

Phase 6 implements the release policy API and durable activation state machine. The local runner can submit real Pact evidence, obtain an ALLOW/BLOCK decision, reserve the deployment slot, and cancel that reservation. Phase 10 adds the fixed host runner for actual verified activation, coexistence, migration, and recovery; see [demo.md](demo.md). The backend never mounts the Docker socket or executes deployment commands.

## Required evidence

A release describes one exact Docker image ID (`sha256:…`), a SHA-256 behavior-configuration hash, and the complete map of served API line IDs to immutable specification revision IDs. A tag or version label is insufficient identity. All active/deprecated lines in this single-provider installation must appear in that manifest or in the explicit retirement list.

| Operation | Required checks |
| --- | --- |
| First release of a draft line | Supported-profile self-analysis, at least one protected consumer, and passing trusted verification of every required contract |
| Replace a supported line | Passing structural comparison against **every published revision** on the line and passing verification of all ACTIVE/MIGRATING bindings |
| Add v2 alongside v1 | All checks for v2 plus the retained v1 surface, against the same image/configuration and whole manifest |
| Deprecate a line | Expected line revision; the line stays supported and keeps all checks |
| Complete migration | Same consumer and API, different lines; MIGRATING source, ACTIVE target; exact expected binding revisions; target contract verified in the confirmed active deployment |
| Retire a line | No ACTIVE/MIGRATING bindings; remove through a gated release; retired lines cannot be reintroduced |
| Restore an older artifact | Exact previously successful image/configuration/manifest, re-evaluated against current baselines, required contracts, and policy |

Each required baseline needs exactly one selected COMPLETE/ALLOW analysis at the current engine, normalization, and structural-policy versions. Failed, duplicate, or unrelated selected analyses block the candidate. A line with consumers needs exactly one trusted PASS verification containing the exact set of pinned contracts. A supported line without consumers needs structural checks but no contract report. The reference Pact runner currently supports the two Orders consumers only.

Register specifications, bindings, and contracts before running verification. Explicitly pin the required contract with `POST /api/v1/bindings/{id}/required-contract`:

```json
{"contractId":"<registered-contract-uuid>","expectedRevision":1}
```

Use the revision returned by `GET /bindings/{id}`, rather than assuming it is 1. Selecting the contract increments that revision. The initial pin cannot be replaced in place: a newer contract upload must not silently discard an established downstream expectation. This MVP supports verified migration to another line, not general same-line consumer-build promotion. Unselected uploaded contracts are not implicitly required.

## Trusted local runner

Public `POST /verifications` stores consistency-checked attestations for inspection. These records **cannot authorize a release**. `POST /runner/verifications` additionally requires `X-Nexus-Runner` and binds the evidence to the full manifest and current registry epoch:

```json
{
  "verification": {
    "lineId":"<line-uuid>",
    "contractIds":["<required-contract-uuid>"],
    "providerImageId":"sha256:<64-hex-image-id>",
    "configurationHash":"<64-hex-configuration-hash>",
    "evidence":"<native verifier JSON as a string>"
  },
  "manifest":{"<line-uuid>":"<revision-uuid>"}
}
```

The evidence rules in [contracts.md](contracts.md) still apply: exact contract hashes, provider identity, Pact version, complete nonzero interaction coverage, and consistent results. The backend validates these facts but does not independently prove that Pact executed or Docker is healthy. Possession of the local runner credential is the trust boundary. It is not multi-user authorization or signed provenance.

`dev.sh` creates a random 32-byte credential in private `.env`, preserving it across runs. Older `.env` files gain it without changing their database password. The backend accepts a configured token of at least 32 characters, returns 503 `RUNNER_DISABLED` if missing/too short, and returns 403 `RUNNER_REQUIRED` on missing/incorrect request credentials. Keep it out of UI bundles, requests made by browser code, shell history, and reports. The supplied runner passes it through the process environment and HTTP header. All mutations also require the existing `X-Nexus-Request: 1`, JSON content type, and bounded fixed-length body.

## Decisions and freshness

`POST /api/v1/releases/decisions` accepts:

```json
{
  "id":"<new-decision-uuid>",
  "action":"RELEASE",
  "providerImageId":"sha256:<64-hex-image-id>",
  "configurationHash":"<64-hex-configuration-hash>",
  "surfaces":[{
    "lineId":"<line-uuid>",
    "revisionId":"<candidate-revision-uuid>",
    "analysisIds":["<analysis-for-each-supported-baseline>"],
    "verificationIds":["<trusted-verification-uuid>"]
  }],
  "retireLineIds":[]
}
```

Both ALLOW and BLOCK are successful HTTP 200 policy evaluations. Invalid references or malformed input produce HTTP errors. Decisions are immutable and include required baseline/candidate hashes, protected binding revisions, selected contract/build hashes, manifest/hash, exact request/evidence IDs, registry epoch, and policy/tool versions. `activationCompleted` is always false on the decision: consult the attempt/deployment resources for actual state.

A global registry epoch conservatively invalidates decisions and trusted verification after any API, line, specification, binding, contract, or publication change. This includes unrelated draft uploads and API metadata edits. Creating an unbound consumer identity does not change policy inputs or advance the epoch; its subsequent binding does. Analyses remain reusable for identical immutable spec inputs and current analysis policy; their historical consumer snapshot is not used as current release policy. Required consumers are selected again from current bindings.

There is one deployment slot for this MVP. Its short database lock serializes decisions, verification admission, and claims. Registry triggers use a nonblocking lock and reject writes during a reservation. The freeze lasts through activation/recovery, including unrelated lines. Reads and evidence inspection remain available. There is no long transaction across a Docker operation. Retry a busy database response after the competing transaction finishes; a held reservation requires its owner to complete, cancel, or recover.

## Attempts, fencing, and recovery

Runner-only `POST /runner/releases/claims` accepts `attemptId` and `decisionId`. It rechecks ALLOW, epoch, and tool/policy versions, then allocates an increasing fence. Only one claim wins. Each transition must provide that fence.

```mermaid
stateDiagram-v2
    [*] --> RESERVED: claim fresh ALLOW
    RESERVED --> CANCELLED: cancel before activation
    RESERVED --> ACTIVATING: begin
    ACTIVATING --> SUCCEEDED: exact healthy observation
    ACTIVATING --> RECOVERY_REQUIRED: mismatch or unhealthy
    ACTIVATING --> RECOVERED: confirm previous deployment
    RECOVERY_REQUIRED --> RECOVERED: confirm previous deployment
```

Endpoints under `/runner/releases/attempts/{id}`:

- `begin`, `cancel`: `{"fence":1}`. Cancel is legal only before activation begins.
- `complete`: `fence`, `providerImageId`, `configurationHash`, `manifest`, `healthy`, `absent`. Exact healthy identity with `absent:false` publishes revisions, updates line lifecycle, and atomically switches the active pointer. Any mismatch records RECOVERY_REQUIRED without publication and retains the reservation.
- `recover`: the same observation shape. Confirm the exact previously active deployment is healthy; if none existed, confirm absence with `absent:true` and empty image/configuration/manifest. A mismatching observation is rejected and retains the reservation.

The local runner must inspect the real container, restore the previous artifact if necessary, and then report the observed state. An interrupted ACTIVATING attempt stays visible after restart; it does not expire. Never unlock by editing database rows or starting a second activation. Recovery cannot declare a previously failed candidate successful: get fresh evidence and a new attempt after reconciliation.

Decisions and attempts use caller-supplied UUIDs for retry identity. Reusing a decision UUID with changed inputs gives `IDEMPOTENCY_CONFLICT`; exact requests return the stored decision, even if it is now stale. A claim retry returns the existing attempt. Transition retries with identical payloads return the current attempt state; changed payloads conflict. Array order is part of input identity. Use new IDs for new work. Immutable journal entries preserve transition order and payload hashes, while the attempt records current state.

Read `/releases/deployment`, `/releases/attempts/{id}`, and `/releases/attempts/{id}/events` to reconcile an interrupted request. ALLOW alone never changes line status. Database integration tests retain synthetic trusted observations for policy edge cases. Phase 10 additionally exercises real provider inspection/replacement, publication, consumer traffic, migration, and recovery. The historical Phase 6 scenario only claims/cancels its disposable candidates.

## Reasons and limits

Common BLOCK reasons: `STRUCTURAL_EVIDENCE_REQUIRED`, `INVALID_STRUCTURAL_SELECTION`, `TRUSTED_CONTRACT_EVIDENCE_REQUIRED`, `INVALID_VERIFICATION_SELECTION`, `CONTRACT_NOT_SELECTED`, `NEW_LINE_REQUIRES_CONSUMER`, `OMITTED_SUPPORTED_LINE`, `PROTECTED_CONSUMERS`, `RETIRED_LINE`, and `UNKNOWN_RESTORE_ARTIFACT`. Reports attach the relevant line, revision, or binding ID. Malformed relationships fail with HTTP 400/404/409; failed checks do not become ALLOW.

State conflicts include `STALE_DECISION`, `DEPLOYMENT_RESERVED`, `STALE_FENCE`, `INVALID_STATE`, `REGISTRY_FROZEN`, `RECOVERY_MISMATCH`, and `MIGRATION_NOT_VERIFIED`. The existing safe problem response supplies `code`, `detail`, and `requestId`.

Requests are bounded to 20 served lines and 20 retirements, 100 analyses/verifications per surface, and the existing upload limit. More than 100 historical baselines or protected bindings per line blocks with `BASELINE_LIMIT`/`BINDING_LIMIT`. There is no force-release override, automatic lease expiry, gateway, multi-provider scheduler, or deprecation-notice editor. Retirement is permanent in this MVP. Credential holders and the local database owner are trusted.

Run `./scripts/verify-phase6.sh` for policy/database tests, real Pact allow/block decisions, exclusive reservation, persistence after recreation, UI regression checks, and database recovery. See [development.md](development.md) for prerequisites and evidence locations. The release UI, generated management SDK, and fixed automated activation are implemented; use `./scripts/verify-phase10.sh` for current acceptance.

Phase 8 exposes bounded decision and attempt history through `GET /releases/decisions` and `GET /releases/attempts`, ordered by creation time and ID descending. Both accept limit 1–100 (default 50) and offset 0–10000. Decision summaries omit the full report; retrieve the detail by ID. These read-only endpoints support the [functional interface](interface.md) and generated Java SDK. No lifecycle authority or schema changed.
