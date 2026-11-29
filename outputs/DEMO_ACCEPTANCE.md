# Nexus demonstration and acceptance

The MVP succeeds when a reviewer can see an unsafe API replacement rejected, understand which consumers are exposed, and watch a safe version migration with real requests and metrics. All steps must run locally using supplied commands and documented prerequisites.

This is the full MVP acceptance specification. Phase 1 has verified a subset of toolchain, compatibility, contract, and SDK behavior; see `PHASE1_REPORT.md`. The full registry/release/migration scenario and performance targets have not been executed.

## Reference API and consumers

Use a small read-only Orders API with a deterministic `GET /orders/{id}` operation. Route mounts are `/api/v1` and `/api/v2`; each line's specification retains logical operation paths. Deterministic data avoids database migrations obscuring the compatibility demonstration.

The v1 response promises `id`, `status`, `totalCents`, and `currency`; the schema lists these fields as required. The v2 response keeps `id`/`status` and replaces the money fields with `total.amountMinor` and `total.currency`. Currency units remain minor units; the migration must not silently divide amounts or change rounding behavior.

| Consumer | Expectations | Purpose |
| --- | --- | --- |
| invoice-worker v1 | Reads `totalCents` and `currency`, then formats an invoice value | Demonstrates a confirmed failure when promised money fields disappear. |
| fulfillment-worker v1 | Reads `id` and `status` | Demonstrates that operation-level potential impact can be broader than the interactions that fail. |
| invoice-worker v2 | Reads `total.amountMinor` and `total.currency` | Demonstrates an explicit client/contract migration. |

Consumer tests must assert their actual domain result, not merely that a raw HTTP request returned 200. Contract matchers should protect the fields they use without demanding unrelated fields or exact incidental values.

## Functional acceptance sequence

1. **Start and establish the baseline.** Run the documented Compose/demo-start command, register Orders v1, and run both consumer builds. Show successful Pact verification and v1 requests in Grafana.
2. **Propose a breaking replacement.** Upload a candidate that removes required money fields from the v1 surface. The report identifies the field removals, explains the broken guarantee, and lists both consumers as potentially exposed through the changed operation.
3. **Inspect consumer evidence.** Invoice verification fails. Fulfillment's selected interactions pass. Show the distinction in the report instead of calling every consumer broken.
4. **Attempt the release.** The supplied command exits nonzero and records a blocked decision. Confirm that the active image and v1 response remain unchanged. This is the primary protection proof.
5. **Show migration guidance.** The generic advice explains retaining old fields within v1 or introducing a new major line. The Orders migration guide supplies the specific money-field mapping and client change.
6. **Introduce v2 safely.** Build a combined artifact that preserves v1 and adds v2. Verify all retained v1 contracts plus the new v2 invoice contract. Obtain an allow decision and activate the exact tested image.
7. **Migrate one consumer.** Run invoice-worker v2 successfully, update its registration deliberately, and keep fulfillment-worker on v1. Both actual paths continue to work.
8. **Inspect adoption and operations.** Show registered migration state separately from traffic share. Display request volume, latency, and controlled errors from real synthetic requests. Label the workload as synthetic.
9. **Prove a lifecycle guard.** Attempt to retire v1 while fulfillment still depends on it; Nexus refuses. Explain that low or zero observed traffic would not change that result.

Interview walkthrough preparation is out of scope following the user's update. Keep this sequence as engineering acceptance coverage; document initial dependency downloads and cold builds separately.

## Secondary demonstrations

- **Behavior can diverge from the spec.** Keep the OpenAPI document unchanged but make the candidate emit the wrong type for a promised field. Structural comparison is clean; a real Pact interaction fails; the gate blocks.
- **Evidence can become stale.** Change a registered contract or baseline after an allow decision. Activation with the earlier evidence fails and requests revalidation.
- **The control plane is independent.** Stop Nexus while the provider is running. Existing v1/v2 consumer requests continue; new releases cannot proceed.
- **Failure is not success.** Force analysis failure or select no required interactions. The result is an error and no activation occurs.

These are automated acceptance scenarios, not requirements for an interview presentation.

## Compatibility fixture matrix

| Case | Expected outcome |
| --- | --- |
| Identical documents | Complete analysis with no contract changes. |
| Added endpoint or optional request property | Informational/nonblocking result under the pinned policy. |
| Removed operation | Blocking finding and potential impact on its registered consumers. |
| Removed required response property | Blocking finding with a useful field location. |
| Removed deprecated endpoint or required property | Still blocking while the line is supported; deprecation never waives protection. |
| Sunset/stability extension or payload property named `deprecated` | Extension bypass rejected; ordinary payload property remains intact during normalization. |
| Removed optional response property | Visible finding; exact pinned severity documented; Pact failure still blocks if a consumer relies on it. |
| Newly required query parameter/body property | Blocking finding. |
| Incompatible response type | Blocking finding. |
| Narrower request enum / wider response enum | Directional outcomes verified and documented. |
| Changed schema through an internal reference | Affected operation/field is reported. |
| Unknown consumer operation mapping | Conservative line-level potential impact. |
| Invalid YAML or invalid OpenAPI | Rejected before a release decision. |
| Unsupported dialect/composition/recursive schema | Explicit unsupported result, no pass. |
| HTTP, file, or relative external reference | Rejected without fetching the resource. |
| Oversized document, parser depth/alias abuse | Bounded rejection, no application exhaustion. |
| Engine crash, timeout, malformed JSON | Explicit error, no pass, temporary files cleaned up. |

The fixture matrix defines the advertised profile. Do not claim exhaustive compatibility coverage merely because the engine supports additional checks.

## Release and persistence acceptance

| Requirement | Observable proof |
| --- | --- |
| Immutable revisions | Conflicting content cannot replace an existing revision; analysis retains the original hash. |
| Durable history | APIs, bindings, reports, and release attempts remain after ordinary restart. |
| Real database behavior | Flyway, constraints, and concurrency tests run against PostgreSQL via Testcontainers. |
| Exact artifact use | Candidate verification and activation reference the same local image ID and configuration/spec manifest. |
| Required evidence | Missing/failed/errored/zero-interaction results block activation. |
| Staleness handling | Changes to image, behavior configuration, specs, normalization, contracts, baselines, registrations, tools, or policy invalidate the decision. |
| Whole-provider checking | A new v2 release cannot regress or remove retained v1 behavior without being blocked. |
| Concurrent requests | Only one release reserves the local deployment slot; repeated requests do not duplicate state transitions. |
| Honest deployment status | Failed/interrupted deployment does not become released; recovery reconciles actual state. |
| Safe lifecycle | Deprecation keeps verification obligations; active and migrating bindings both block retirement and require contract verification. |
| Local trust boundary | Cross-origin mutations are rejected; no arbitrary commands/URLs or Docker socket in Nexus. |

## Interface and tooling acceptance

The browser supports API/spec registration, version comparison, report inspection, consumer bindings, lifecycle status, release history, and monitoring navigation. Tests cover the main user journey and important error states. Reports remain readable at ordinary laptop widths and controls are keyboard-accessible.

The generated Java SDK builds, regenerates deterministically, and is used by a separate example against the live management API. Invalid API calls expose understandable errors. SDK documentation does not imply a published package exists.

The migration guide includes before/after responses, field mapping, client changes, new base URL, contract-test commands, validation steps, and coexistence/deprecation expectations. Generic advice does not pretend to know a semantic mapping that was not supplied.

## Observability and performance acceptance

Prometheus scrapes both Nexus and the provider. Provisioned Grafana panels show traffic by line, errors, and latency based on actual requests. The dashboard states its time window and shows no-data states correctly. Runtime requests keep working if monitoring fails.

Avoid high-cardinality labels. Consumer IDs are bounded to known demo values if used at all. Logs correlate failures with analysis/release IDs but omit secrets and payloads by default. No fake metric values or screenshot-only functionality qualify.

Use a small reproducible warm workload and report host CPU/memory, allocated container resources, duration, concurrency, request count, p50/p95, and error rate. Measure a representative comparison fixture separately. A useful initial target is a sub-two-second comparison of the small demo specs and a responsive UI, with the engine's hard timeout as a separate safety bound. These are provisional engineering targets, not current benchmark claims.

Document startup time, peak memory, required disk space, and scrape delay after measurement. Prefer bounded resource use and explainable bottlenecks over chasing a throughput number unrelated to the demo.

## Reproducibility and completion

The documented full demo must run from a fresh local data directory and repeat successfully. Seed operations must be idempotent; destructive reset commands must state exactly which demo data they remove. Provide a happy path and common Docker/port/dependency troubleshooting.

The final local source directory contains the functional backend and UI, API specifications, compatibility fixtures, real Pact tests, generated SDK workflow, monitoring configuration, release/check scripts, professional README, architecture/decision records, migration guide, test commands, third-party notices, and current project state.

The README should lead with the demonstrated problem and include a screenshot/diagram, quickstart, eight-step story, architecture, supported scope, build/test commands, and honest limitations. Any CI workflow calls the same checks and only becomes active if the user later publishes it.

MVP completion requires observed evidence for these conditions. Repository initialization and publication are intentionally left to the user and are not completion tasks for the assistant.
