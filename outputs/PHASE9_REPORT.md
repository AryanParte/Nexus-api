# Nexus Phase 9 — monitoring and measured resilience

Phase 9 is complete. Nexus exposes bounded operational metrics and structured correlation logs; local Prometheus and Grafana show actual provider usage, latency, errors, version request share, compatibility analysis, and release evaluation outcomes. No schema migration or release policy change was required.

## Delivered

- Micrometer's Prometheus registry, using the existing Spring Boot dependency management. HTTP meters use handler templates with tag budgets; custom timers use finite enums, never resource names/IDs or request contents.
- Analysis end-to-end and compatibility-engine durations/outcomes, plus release-evaluation durations/outcomes. Evaluation metrics count calls/retries, not unique decisions or activations.
- An optional Compose overlay with pinned Prometheus 3.16.0 and Grafana OSS 13.3.2 Ubuntu, checked read-only/non-root containers, bounded memory, loopback ports, and rotated Docker logs. Prometheus retention is six hours/128 MB.
- Provisioned datasource/dashboard JSON, five-second scrapes, two-minute rate windows, explicit no-traffic behavior, and separate scrape health.
- A reference-provider monitoring sandbox with explicit v1/v2 money schemas, opt-in 120 ms delays/503 responses, per-version timing, and validated request-ID logging. Existing Pact fixture behavior is retained.
- A bounded traffic tool with schema/correlation validation, raw timings, expected-error accounting, and reproducible measured output. A Monitoring route links the application to local Grafana.
- Local run/configuration guidance in [monitoring.md](../docs/monitoring.md), including metric definitions, histogram limits, cardinality, correlation, and stop/recovery behavior.

## Verification

Final stable-input run **`20261129T023857Z-200bfb` passed**:

- **111 automated tests:** 73 backend, six SDK, seven consumer, five provider, twelve frontend, and eight local-helper tests. JVM reports have zero failures, errors, or skips.
- **21 browser checks:** seven retained health checks, eleven functional management workflows, and three monitoring/dashboard checks.
- All 57 generated Java SDK sources match across three clean generations and the compiled build. The standalone SDK example and real positive/negative Pact release decisions still pass.
- All ten dashboard queries return real data. The initial healthy, idle provider reports zero rate with undefined latency. A total of 340 measured requests produces exactly **204 v1 + 136 v2** observations.
- The controlled workload produces exactly 48 expected 503s and 48 delayed responses, with zero unexpected responses. Both version responses are validated.
- Stopping Prometheus/Grafana leaves provider traffic and Nexus management reads available; restarting monitoring restores healthy targets/dashboard access.
- Structured logs contain matching validated correlation IDs from both services and omit the supplied sensitive query/header marker.
- Every monitoring port is observed on loopback; the three additional services run non-root with read-only roots and memory limits. Main PostgreSQL remains internal.
- Container recreation preserves installation, registry, reports, and release decisions. Database outage/recovery still behaves correctly. All disposable resources are cleaned.

[PHASE9_EVIDENCE.json](PHASE9_EVIDENCE.json) contains source/image identities, checks, upgrade evidence, and results. [PHASE9_MEASUREMENTS.json](PHASE9_MEASUREMENTS.json) preserves workload details/raw samples, queried series, and the resource snapshot. Earlier failed compilation evidence and the successful pre-layout-refinement run remain under `work/evidence/phase9`; only the final run above describes the delivered source snapshot.

## Observed performance

These are client-side nearest-rank timings on macOS ARM64, with Docker Desktop configured for **8 CPUs and 7.75 GiB**. The client creates a new HTTP/1.1 connection per request. Normal provider and management workloads use four workers without pacing; the 240-request controlled workload uses four workers with a 400 ms pause after each response. The outage workload uses two workers. This is a bounded functional performance check, not a sustained throughput or capacity benchmark.

| Workload | Requests | HTTP errors | p50 ms | p95 ms |
| --- | ---: | ---: | ---: | ---: |
| Normal provider traffic | 100 | 0 | 4.963 | 30.653 |
| Controlled slow/error traffic | 240 | 48 | 5.818 | 128.351 |
| Provider traffic while monitoring is stopped | 30 | 0 | 5.595 | 31.171 |
| Management reads (`/api/v1/system`) | 40 | 0 | 3.325 | 5.071 |

The 48 controlled HTTP errors are intentional and validated. Slow responses had median **126.860 ms**, consistent with the configured 120 ms delay plus ordinary processing/client overhead. Normal responses within the paced workload had p95 **11.834 ms**.

The baseline's first requests per worker took approximately 30–31 ms, while the last requests took approximately 3–9 ms. This is consistent with warm-up overhead, but the run does not isolate JIT, connection, or host scheduling costs. No unexpected response failures or evidence requiring speculative optimization was found. The captured Docker CPU/memory values are a snapshot after monitoring restart, not peak-load or steady-state measurements. Histogram p95 estimates on Grafana differ from raw client percentiles by design.

## Local workspace

The verified images now run at:

- [Nexus](http://localhost:9080/#monitoring)
- [Grafana dashboard](http://localhost:3001/d/nexus-overview/nexus)
- [Prometheus](http://localhost:9091)
- [Monitoring provider health](http://localhost:18081/health)

This workspace uses Prometheus **9091** to preserve the unrelated Relay stack on 9090. The private `.env` records the override; the general default is still 9090. Existing installation identity, registry/consumer/decision/attempt rows, and the deployment slot are unchanged. Schema remains V5. The sandbox neither seeds the management registry nor claims an active release.

Actual browser screenshots were visually reviewed:

- [Provider traffic, error rate, latency, and version share](phase9-screenshots/grafana-dashboard.png)
- [Compatibility, release evaluations, and scrape health](phase9-screenshots/grafana-platform.png)

```sh
./scripts/monitor.sh up
./scripts/monitor.sh traffic
./scripts/monitor.sh down
./scripts/verify-phase9.sh
```

Traffic is bounded and stops on completion; dashboard activity ages out after its lookback window. Re-run `traffic` to generate new samples. `down` stops/removes only monitoring containers and retains their volumes and the main database.

## Limits and next work

Version share measures requests in this sandbox, not registered consumer adoption or release activation. Matching ALLOW/contract PASS metrics are not permission to deploy. Process counters reset on restart; database evidence stays authoritative. No public hosting, alert delivery, distributed tracing, log aggregation service, or enterprise capacity claim is included.

Phase 10—automated gated activation, coexistence, migration, and recovery—is not started. Phase 11 final acceptance/publication documentation remains. Phase 9 changes remain local and uncommitted; the prior Phase 8 publication authorization was for that snapshot. No Git write operations or publication were performed in Phase 9. Interview walkthrough work remains excluded.
