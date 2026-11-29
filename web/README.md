# Nexus web interface

The React/TypeScript application provides a live health overview, API registry/detail and uploads, compatibility reports, consumer bindings/contracts, and release decisions/history. Read `../docs/interface.md` for the complete workflow and limitations.

## Develop and verify

From the project root:

```sh
./scripts/dev.sh web
./scripts/npm-local.sh --prefix web test
./scripts/npm-local.sh --prefix web run build
./scripts/verify-phase8.sh
```

The dev helper uses the private local environment and starts Vite on loopback 5173, proxying relative `/api` and `/actuator` requests to the configured backend. Stop the full stack and use the documented host development loop when running a host backend. Production assets are served from the same origin by Spring. No external assets or APIs are required.

## Structure and behavior

`App.tsx` provides the navigation shell and hash-based routes. `Overview.tsx` retains the validated live connection check. Registry, Compare, Consumers, and Releases modules own their workflows. `management.ts` is the typed fetch layer; `ui.tsx` contains shared fields, request state, and file inputs. No second generated client or router library is required.

Read responses are cancelled when inputs change or views unmount; old responses cannot replace current selections. Management requests have a 60-second deadline, explicit safe error details, bounded list pagination, encoded-request size checks, and mutation headers. The overview retains its eight-second health check. Mutations are never automatically retried. Browser requests never include a runner token.

Contract pins, migration start, metadata updates, and deprecation use optimistic revisions. Full release policy remains on the backend; browser badges do not authorize anything. ALLOW, PASS, potential impact, and completed activation are separate states. Unknown statuses use neutral styling. Unsaved forms are not persisted across navigation.

Twelve focused frontend tests cover health behavior, mutation headers, payload size, conflicts, pagination, obsolete responses, unknown states, field descriptions, and clearing prior contents after a rejected file. The real browser workflow additionally exercises registration through blocked-release inspection, mobile/keyboard behavior, exports, and recovery.

The pinned React 19.3.1, Vite 8.4.0, TypeScript 7.0.2, and Vitest 5.1.2 dependencies are unchanged. Use the workspace Node/npm helper. Build output and dependencies remain ignored local artifacts. Monitoring and actual Docker activation are later phases.

The Phase 9 Monitoring route links to local Grafana and explains the independent traffic sandbox, scrape delays, and no-traffic behavior. It does not fetch or invent metric values.
