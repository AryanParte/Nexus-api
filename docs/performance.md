# Performance and resource measurements

Nexus is a small local demonstration, not a throughput benchmark. `./scripts/verify.sh` records comparison timings, provider traffic, Docker resource allocation, sampled working-set memory, and local tool/cache disk use in each fresh `work/evidence/phase11/<run>/report.json`. The observed workload below is separate from the overall acceptance result.

The later [portfolio verification rerun](../outputs/PORTFOLIO_RESULTS.md) records the latest observations for the same methodology. The table below preserves the original Phase 11 measurements rather than replacing their historical values.

## Observed Phase 11 workload

Measured on November 29, 2026, run `20261129T202651Z-aaece5`. The underlying data is preserved in [Phase 11 measurements](../outputs/PHASE11_MEASUREMENTS.json); see the [phase report](../outputs/PHASE11_REPORT.md) for the overall acceptance result.

| Measurement | Observation |
| --- | --- |
| Host | Apple M3, 8 logical CPUs, 16 GiB RAM, macOS ARM64 |
| Docker VM | 8 CPUs; 7.75 GiB allocated |
| Comparison requests | 3 warmup + 20 measured; one worker; 0 errors |
| Comparison p50 / p95 / maximum | 42.7 / 260.3 / 277.5 ms |
| Cached build + fresh database startup | 13.38 s |
| Recreate containers, retained database | 17.50 s |
| Existing host tool/dependency/browser caches | 1.85 GiB; Docker storage excluded |

The comparison workload produced **2 Docker working-set samples**. Maxima across those samples were:

| Container | Sampled maximum memory |
| --- | --- |
| app | 278.8 MiB |
| grafana | 313.4 MiB |
| orders-monitor | 159.0 MiB |
| postgres | 44.5 MiB |
| prometheus | 33.9 MiB |

The separate provider workload recorded:

| Workload | Requests / workers / pause | Client p95 | Expected HTTP errors | Unexpected responses |
| --- | --- | --- | --- | --- |
| Normal sandbox | 100 / 4 / none | 19.7 ms | 0 | 0 |
| Controlled delay/error sandbox | 240 / 4 / 400 ms per worker | 131.3 ms | 48 (20%) | 0 |

The controlled run lasted 26.328 seconds and included 48 intentional 120 ms delays. These injected failures demonstrate metric behavior; they are not unexplained application errors. The normal burst lasted only 0.14 seconds and is not a sustained-throughput benchmark.

These observations meet the provisional small-fixture comparison target. They do not measure a process-lifetime peak, concurrent capacity, or cold-host startup. Other local stacks were running during the test.

## Workloads

The comparison workload uses the registered Orders baseline and a candidate with its paths removed. Three warmup requests precede 20 measured sequential HTTP requests, with a 100 ms pause between them. Each response must be COMPLETE/BLOCK. Timing includes HTTP transport, validation, the oasdiff subprocesses, normalization, and database persistence. p50/p95 use nearest-rank observed samples. The provisional p95 target is two seconds for this small fixture; it is recorded as an observation, not a production SLA or a hard compatibility-policy condition.

The monitoring workload runs real bounded HTTP/1.1 requests against the independent sandbox. The report includes client concurrency, per-worker pause, request counts, per-version/scenario latency, expected errors, unexpected responses, and correlation checks. Controlled errors and 120 ms delays are explicitly synthetic inputs. The gate-controlled deployment separately runs the actual compiled invoice/fulfillment clients; no request counters are fabricated.

## Resource scope

Docker reports CPU/memory allocation for its VM and working-set samples for only the disposable acceptance containers. Sampling runs approximately every two seconds plus `docker stats` command time during the comparison workload. The maximum of those samples is a **sampled peak**, not a process-lifetime/RSS peak; brief spikes may be missed. CPU percentages are samples, not per-request CPU attribution. Other local projects may compete for host resources.

Host disk measurements cover the existing workspace's toolchain archives/installations, Maven cache, npm cache, and browser binaries. These caches include previous builds and are not a minimum installation size. Docker image layers, build cache, and named volumes consume additional space. Initial remote downloads vary with the network and are not included in cached startup timing. Use the recorded cache sizes plus Docker storage usage when budgeting a machine; no universal minimum disk/RAM claim is made.

`compose-up.seconds` includes the image build and readiness wait for a fresh database with warm local caches. `compose-recreate.seconds` measures recreating containers with a retained database, and restart checks record control-plane/database recovery independently. Provider replacements have a brief downtime window because one host port is reused.

## Interpreting the dashboard

Prometheus scrapes every five seconds; rate, error-share, and histogram p95 queries use a two-minute window. Allow at least two scrapes for rate panels. No traffic means zero rates and undefined latency/share; absent scrapes do not prove health. Percentages are fractions with explicit 0–100% axes. Histogram p95 is bucket-based server timing and is different from measured client p95, which includes connection/transport overhead.

The provider's synthetic delay/error controls are disabled for gate-controlled releases. Use `monitor.sh traffic` for the sandbox workload and `demo.sh traffic` for actual migrated-client traffic. Metrics reset with provider processes; PostgreSQL retains release history across those replacements.

## Known costs

Validation uses self-comparison, and a complete compatibility analysis invokes several bounded oasdiff processes. Each subprocess has its own deadline; the end-to-end request can exceed that deadline. There are separate bounded admission slots for upload validation and analysis, no result cache, and synchronous terminal-result persistence. This favors explicit failure semantics and simple operation over high-volume batch throughput. The current measurements do not establish sustained capacity, cold-host performance, or behavior on unverified host architectures.
