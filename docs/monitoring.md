# Local monitoring and measured workloads

Nexus uses Spring Boot Actuator/Micrometer, Prometheus, and a provisioned Grafana dashboard. The application does not call the monitoring services. Prometheus pulls metrics every five seconds; an unavailable metrics stack does not interrupt management or provider requests.

## Run

```sh
./scripts/monitor.sh up
./scripts/monitor.sh traffic
```

The first command builds/starts the normal Nexus workspace plus the optional monitoring services. PostgreSQL data is retained. Open [Grafana](http://localhost:3001/d/nexus-overview/nexus) or select **Monitoring** in Nexus. Grafana is a local anonymous Viewer with login and sign-up disabled. Dashboard JSON and datasource provisioning are maintained under `infra/grafana`; edits are made in those files. No hosted services or plugins are required.

The separate `orders-monitor` service exposes [the reference provider](http://localhost:18081/health). It serves `/v1/orders/42` with `totalCents: 1299` and `/v2/orders/42` with `total: {amount: "12.99", currency: "USD"}`. The legacy `/orders/42` Pact fixture remains available. Explicit paths demonstrate different traffic streams. This sandbox is **not an active release in Nexus**, does not claim a release reservation, and does not mark registered consumers migrated. For gate-controlled activation and its separate dashboard, see [demo.md](demo.md).

The standard bounded workload makes 240 HTTP requests, using four closed-loop workers and a 400 ms pause after each response. Six of every ten requests use v1; four use v2. Both versions receive controlled 503 responses (20% overall) and 120 ms delays (20% overall). Successful responses are validated against the expected version schema, including the money representation. Request IDs are checked in response headers. Expected 503s count as HTTP errors; unexpected responses fail the workload. Reports include raw timings and separate normal, slow, and error summaries in `work/traffic-result.json`.

```sh
./scripts/monitor.sh traffic --normal --count 100 --interval 0
./scripts/monitor.sh status
./scripts/monitor.sh logs
./scripts/monitor.sh down
```

`down` removes only `orders-monitor`, Prometheus, and Grafana containers, preserving monitoring volumes and the main Nexus stack. Ordinary `dev.sh` commands still manage the base application. Stop monitoring first before stopping the base application. Never use broad Docker cleanup commands to reset this project.

Default loopback ports are Nexus 9080, provider 18081, Prometheus 9090, and Grafana 3001. Override monitoring ports with `NEXUS_PROVIDER_PORT`, `NEXUS_PROMETHEUS_PORT`, and `NEXUS_GRAFANA_PORT` in the private `.env`; the helper checks range and uniqueness and prints the resulting URLs. The UI link uses default port 3001. Prometheus uses internal Compose DNS, so host port changes do not change scrape targets. PostgreSQL remains internal.

Fault injection requires `ORDERS_DEMO_CONTROLS=true`, set only for the monitoring sandbox. Its GET order routes accept `X-Nexus-Demo: slow` or `error`. It is disabled by default, including in ordinary Pact verification. No arbitrary sleep duration or target URL is accepted by the provider. The traffic client is loopback-only, bounded to 2,000 requests/eight workers, with five-second request deadlines. This is a small reproducible workload, not a load-testing framework or capacity certification.

## Metric definitions

| Prometheus metric | Meaning | Labels |
| --- | --- | --- |
| `http_server_requests_seconds_{count,sum,bucket}` | Framework HTTP request timing; management charts filter `/api/` route templates | Spring method, URI template, status, outcome, exception |
| `nexus_provider_requests_seconds_{count,sum,bucket}` | GET requests to known order routes, including injected delay/errors | `api_version`: v1/v2/legacy; `outcome`: SUCCESS/CLIENT_ERROR/SERVER_ERROR/ERROR |
| `nexus_analysis_seconds_{count,sum,bucket}` | Analysis-service calls, including rejected calls and persistence work | `outcome`: ALLOW/BLOCK/INVALID/UNSUPPORTED/ERROR/REJECTED, as applicable |
| `nexus_compatibility_seconds_{count,sum,bucket}` | Actual engine comparison invocation, including its normalization/process work | finite engine `status` and `decision` enums |
| `nexus_release_evaluation_seconds_{count,sum,bucket}` | Decision-service calls through transaction completion | `outcome`: ALLOW/BLOCK/ERROR |
| `up` | Latest scrape attempt succeeded (1) or failed (0) | configured job/instance |

Evaluation metrics count calls, including identical idempotent retries, rather than unique database rows. They do not count deployments. Analysis rejection includes full capacity or invalid revision selection; rejected calls never become ALLOW. A returned engine error is distinct from a successfully completed compatibility check. Metrics are process-local operational counters; the database remains authoritative for durable history.

No API/consumer names, resource UUIDs, hashes, request IDs, raw query strings, or specification contents are metric labels. Spring uses handler templates; meter filters further cap URI values at 100, methods at 10, statuses at 20, and exception values at 10 for HTTP meters. Values beyond those budgets are denied, so telemetry is intentionally lossy if an unexpected framework tag set exceeds the cap. Provider tags are fixed enumerations. Scrapes also have sample ceilings (20,000 for Nexus, 10,000 for Orders) and three-second deadlines. JVM and pool metrics are provided by Actuator without custom identity dimensions.

Histograms use explicit SLO buckets rather than per-resource percentiles. Provider latency boundaries span 10 ms–5 s; platform duration boundaries span 10 ms–30 s. The `+Inf` bucket retains overflow counts. p95 is a Prometheus histogram estimate; the workload's client p95 uses the nearest-rank raw sample and includes client/network/connection overhead. They need not be equal. Slow work beyond the top finite bucket cannot be precisely resolved by the dashboard.

## Read the dashboard

- **Request rate:** completed requests/second in the last two minutes.
- **Server error rate:** 5xx and unhandled-error observations divided by all requests on the version. Client 4xx responses contribute to the denominator but not the server-error numerator.
- **p95 latency:** estimated from aggregated histogram buckets; sum rates before taking the quantile.
- **Version request share:** each version's observed requests divided by v1+v2 traffic. Legacy fixture traffic is excluded. This measures request mix, not the number of consumers or migration completion.
- **Compatibility/release outcomes:** extrapolated two-minute counter increases; fractional values can occur. Replays count again. ALLOW is eligibility, never activation confirmation.
- **Scrape health:** inspect this before interpreting an absence of new data. Healthy scrapes do not establish API correctness or dependency readiness.

Provider timers are registered with zero counts at startup. With healthy scrapes and no requests, rate is zero while p95/error ratio/version share are undefined. These panels show gaps/no data instead of fabricated healthy values. At least two samples are required for `rate`; allow 10–15 seconds initially. After traffic stops, the two-minute lookback may show prior activity until it ages out. Stopping Prometheus leaves historical points but no new samples. Counters reset after application restart; `rate` handles resets. Prometheus retains at most six hours/128 MB of history, whichever bound is reached first. Grafana itself does not store metric samples.

Structured JSON request logs include validated `X-Request-Id`, status, and duration. Nexus preserves that ID in analysis/release log context. Orders adds only the finite route-version category. Invalid IDs are replaced with UUIDs. Logs omit bodies, query strings, credentials, and arbitrary request headers; this is correlation logging without a tracing backend. Nexus and monitoring containers rotate Docker logs at 10 MB per file, keeping three files. No OpenTelemetry collector, Loki, or distributed tracing infrastructure is introduced.

## Verification and measurement

```sh
python3 scripts/bootstrap-local.py
./scripts/verify-phase9.sh
```

The full verifier builds a disposable stack on random loopback ports, reruns the existing backend/SDK/Pact/UI checks, and checks the monitoring path. It observes no traffic before the workload; validates real version responses, exact scraped request counts, slow responses and expected errors; evaluates every dashboard query; renders Grafana in Chromium; checks structured log correlation/redaction; stops Prometheus and Grafana while confirming API traffic still succeeds; and confirms monitoring recovery. It preserves reports, source/image hashes, screenshots, hardware/workload details, and a container resource snapshot under `work/evidence/phase9/<run>/`, then removes its own resources.

See `outputs/PHASE9_REPORT.md` for actual measurements and limits from the verified phase. Do not interpret intended tests or a screenshot alone as completed acceptance.

## Sources and dependency choices

The existing Spring Boot version manages Micrometer and its Prometheus registry; standalone SDK/Pact dependency management remains independent. [Spring Boot metrics documentation](https://docs.spring.io/spring-boot/reference/actuator/metrics.html) describes HTTP instrumentation and histogram configuration. [Micrometer meter filters](https://docs.micrometer.io/micrometer/reference/concepts/meter-filters.html) provide tag budgets. [Prometheus histogram guidance](https://prometheus.io/docs/practices/histograms/) explains aggregation and quantile approximation. [Grafana provisioning](https://grafana.com/docs/grafana/latest/administration/provisioning/) supports committed dashboards/datasources, while [anonymous access](https://grafana.com/docs/grafana/latest/setup-grafana/configure-access/configure-authentication/anonymous-auth/) supplies the local Viewer role. Prometheus 3.16.0 and Grafana OSS 13.3.2 Ubuntu are pinned by registry digest in `infra/images.lock.json` and the Compose overlay. The deployment remains local and unauthenticated at its loopback boundary; it is not a public-host configuration.

Current full verification is `./scripts/verify.sh`; [performance.md](performance.md) records the final measured comparison/resource workload and its limits. The percentages use fractional values with explicit 0–100% axes.
