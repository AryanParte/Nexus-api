# Nexus Phase 8 — functional management interface

Phase 8 replaces the connection-only shell with a working API lifecycle interface. Registry, comparison, consumer expectations, and release evidence workflows run against the existing backend. The trusted runner retains activation/recovery authority; no runner credential is exposed in browser code.

## Delivered

- A responsive navigation shell with bookmarkable detail routes, keyboard controls, visible focus, a skip link, and the retained live health overview.
- API registration/search, metadata editing, version-line creation, immutable specification uploads/downloads, history, and guarded deprecation.
- Baseline/candidate selection across version lines, comparison history, blocking/informational filters, operation findings, potential consumer impact, migration guidance, and JSON/native export.
- Consumer registration and binding, Pact upload/build identity, explicit required-contract protection, migration start, and separate provider-verification history/results.
- Release candidate forms for the complete served manifest, selected analyses/verifications, optional retirement, and restore evaluation. Decisions show readable reasons, artifact/policy identity, evidence links, freshness, and export.
- Confirmed deployment/reservation state, attempt history, and transition journals. No browser activation, recovery, or migration-completion button bypasses the local runner.
- Two bounded read-only backend history endpoints plus OpenAPI/Java SDK support. Schema V5 is unchanged.
- Typed fetch helpers with bounded collection reads, encoded payload limits, explicit mutation headers, obsolete-read cancellation, timeouts, and safe conflict/error handling.

The interface loads actual registered data. There are no fabricated traffic charts, sample success states, or hosted dependencies. Monitoring remains Phase 9.

## Verification

Final run **`20261129T020725Z-209b45` passed** with **103 automated tests**:

- 71 backend tests, including the new release-history pagination/shape test.
- Six SDK transport tests, seven consumer/selection tests, and two provider tests.
- Twelve frontend tests and five local launcher tests.

The frontend cases cover health behavior, request boundaries, encoded body size, stale conflicts, full bounded pagination, obsolete responses, unknown statuses, accessible descriptions, and rejection of oversized replacement files. Strict TypeScript checking and the production build pass. The regenerated Java SDK has **57 byte-identical Java sources** across clean generations, matching the compiled source inventory.

All **18 browser checks** pass: seven retained health/connection regressions and eleven functional workflow checks. The real browser registers an API/version, uploads baseline and breaking specifications, registers a consumer/Pact contract, protects the expectation, starts migration, compares changes, filters findings, exports reports, evaluates a blocked release, reloads it from history, detects stale evidence, and handles a concurrent edit without overwriting it. It also inspects the real wrong-type Pact failure, exercises keyboard navigation/mobile layout, and recovers from a controlled registry 503.

The full verifier additionally reruns the standalone Java SDK example, real positive/negative Pact verification and release decisions, exclusive reservation, container recreation/persistence, and database outage/recovery. Backend/SDK/example reports have no failures, errors, or skips. Browser checks are additional to the 103 automated unit/integration tests.

[PHASE8_EVIDENCE.json](PHASE8_EVIDENCE.json) preserves source hashes, generation evidence, real results, screenshot hashes, and the local upgrade checks. Earlier development failures are retained as failures; only the final stable-input run is the acceptance claim.

## Screens and usage

Read [the interface guide](../docs/interface.md) for the workflow and restrictions. Actual browser screenshots from the disposable test registry are preserved locally:

- [Registry and revision history](phase8-screenshots/registry.png)
- [Consumer expectations](phase8-screenshots/consumers.png)
- [Compatibility and migration guidance](phase8-screenshots/compatibility.png)
- [Blocked release with stale evidence](phase8-screenshots/release-decision.png)
- [Real Pact verification failure](phase8-screenshots/verification.png)
- [Mobile comparison report](phase8-screenshots/mobile-report.png)

Desktop and mobile renders were visually inspected for legibility, clipping, status distinctions, and navigation. Tables scroll within their panels on narrow screens; the page itself has no horizontal overflow.

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase8.sh
./scripts/dev.sh up
```

The local workspace at **http://localhost:9080** now serves the verified interface and history endpoints. Its installation identity and existing database contents are preserved. No new migration or database reset occurred. Main-workspace data is not automatically seeded; screenshots use disposable acceptance data.

## Important boundaries

A comparison's consumer impact is a dated snapshot, not a contract result. Pact PASS is evidence about selected interactions, not release authorization. An ALLOW decision records eligibility at evaluation time, not completed deployment. Matching registry epochs still require the runner to revalidate policy and claim the reservation.

Optimistic revisions protect metadata, deprecation, contract selection, and migration start. Conflicts retain input and ask the user to refresh/review; mutations are not automatically retried. The release-candidate form reuses its ID for identical retries while inputs remain unchanged. Network timeouts can leave uncertain outcomes, so users must inspect state before retrying.

Unsaved forms do not survive navigation. Collection browsing is bounded by the backend's offset ceiling and is not a transactional snapshot during concurrent edits. This is a small local registry interface; large-catalog virtualization, full public-host security, and monitoring are outside this phase. Required-check raw JSON remains an optional advanced detail; primary decisions and evidence are readable without it.

The UI can register existing consumer-generated contracts and inspect recorded verification; it does not execute arbitrary consumer code or fabricate runner attestations. Active deployment inspection/replacement remains Phase 10. The trusted runner credential stays outside the frontend.

The temporary UI development server and isolated verification/preview resources were cleaned up. Unrelated Docker projects were untouched. Phase 9—observability and bounded performance checks—has not started. Interview walkthrough preparation is excluded. No Git operations or remote publication occurred.
