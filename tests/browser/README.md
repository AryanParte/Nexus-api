# Phase 2 browser verification

`phase2.mjs` uses the pinned local Playwright/Chromium installation to check the real running application. Start Nexus first, then run from the workspace root:

```bash
bash -c 'source scripts/local-env.sh && node tests/browser/phase2.mjs'
```

`NEXUS_BASE_URL` defaults to `http://127.0.0.1:9080` and must be an HTTP loopback origin. `NEXUS_EVIDENCE_DIR` defaults to `work/evidence/phase2-browser`. The script refuses external page requests, publishes nothing, closes its browser contexts, and leaves the application running.

The checks cover the live backend installation identity, desktop connection state and refresh, a 390×844 mobile viewport without horizontal overflow, a controlled HTTP 503 response with diagnostic request ID, recovery through the real backend, and unexpected JavaScript/console errors. Only the intentionally injected API 503 console message is allowed.

Evidence includes `browser-report.json` and full-page desktop/mobile/unavailable screenshots with SHA-256 hashes. A run begins by replacing the report with `RUNNING`, so a failed rerun cannot leave a stale successful report. Read the final status rather than assuming existing screenshots came from a passing attempt.

The initial observed run passed all seven checks against the local Compose application. Its desktop, mobile, and controlled-unavailable screenshots were visually inspected for clipping, layout problems, and readable state labels.

## Phase 8 management workflow

`phase8.mjs` registers a fresh API/version/specification, consumer binding/Pact contract, required expectation, migration start, breaking revision, comparison, and blocked release through the UI. It checks exports, reload, stale evidence, an optimistic conflict, real Pact failure inspection when `NEXUS_PACT_EVIDENCE` is provided, keyboard navigation, mobile overflow, and a controlled registry outage/retry. It refuses external requests and flags any browser runner header.

Run `./scripts/verify-phase8.sh` from the root for the complete disposable workflow with all prerequisites and real Pact evidence. This runs the original seven health/browser regressions as well. Do not run the workflow against a registry you want to leave untouched: it deliberately creates draft data and changes the global epoch. Evidence is written to `workflow-report.json` plus actual screenshots; a failed run remains FAIL and cannot count as acceptance.

Phase 9 adds `check:monitoring` (`phase9.mjs`), invoked by the full verifier with isolated Nexus/Grafana loopback origins. It checks the monitoring navigation, loads the provisioned dashboard, checks datasource HTTP responses, and captures actual rendered charts. PromQL values and exact counters are separately asserted by `scripts/monitoring_check.py`.

Phase 10 `check:release` reads `NEXUS_RELEASE_EVIDENCE` from the real release acceptance run. It checks blocked reasons, migrated binding statuses, actual recovery/success journals, and the active-provider Grafana dashboard. The full verifier supplies URLs and evidence; it does not fabricate runtime state for screenshots.
