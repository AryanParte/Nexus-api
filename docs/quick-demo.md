# Nexus in two to three minutes

Use the prepared local installation to show a **completed, real release sequence**, then generate live client traffic. The two-to-three-minute window excludes downloads, builds, and the full acceptance suite. This is a product demonstration, not a claim that cold setup or every release/recovery test finishes in that window.

## Prepare before presenting

With Docker running on the verified macOS ARM64 host, run from the repository root:

```sh
python3 scripts/bootstrap-local.py
./scripts/demo.sh up
./scripts/demo.sh seed
./scripts/demo.sh scenario
./scripts/demo.sh status
```

The first scenario returns PASS; repeating a completed scenario returns ALREADY_COMPLETE and validates the active runtime. Confirm `runtimeMatchesConfirmed: true`, `pending: null`, and `deployment.reserved_attempt: null`. If an attempt is pending, follow [recovery instructions](demo.md#individual-commands-and-recovery) before continuing. Preserve existing demo history; no reset is required for this presentation.

Print links to the actual stored decisions and activation journal:

```sh
python3 - <<'PY'
import json
from pathlib import Path
config = json.loads(Path('work/demo/config.json').read_text())
steps = json.loads(Path('work/demo/scenario.json').read_text())['steps']
base = config['apiOrigin']
print('Blocked replacement:', base + '/#decision/' + steps['unsafe']['decision']['id'])
print('Coexistence activation:', base + '/#attempt/' + steps['coexist']['attempt']['id'])
print('Protected restore:', base + '/#decision/' + steps['protectedRestore']['decision']['id'])
print('Consumers:', base + '/#consumers')
PY
```

Open the first two links, Consumers, and [Grafana](http://localhost:3002/d/nexus-overview/nexus) in advance. Generate requests with `./scripts/demo.sh traffic --invoice-version v2 --rounds 40` and allow two five-second scrapes. Each round runs both real Java clients: 40 rounds means 80 requests. Repeat once immediately before presenting if the two-minute rate window has gone idle.

## Presentation sequence

| Time | Show | Explain |
| --- | --- | --- |
| 0:00–0:20 | [v1 order](http://localhost:18082/v1/orders/42) and [v2 order](http://localhost:18082/v2/orders/42) | “Invoice and fulfillment share an API. V1 returns integer `totalCents`; v2 uses `total.amount` and `total.currency`. Both versions are serving.” |
| 0:20–0:55 | Stored blocked replacement; follow its Analysis and Verification links | “This proposed v1 replacement removed a field invoice needs. Structural analysis blocked it, invoice's actual Pact interaction failed, and fulfillment's passed. The runner preserved the active v1 provider.” |
| 0:55–1:30 | Coexistence SUCCEEDED journal; Consumers → `release-demo-orders` → v1, then v2 | “The verified artifact retained v1 and added v2. Invoice's old v1 binding is RETIRED; invoice v2 and fulfillment v1 are ACTIVE. Retirement followed actual v2 client requests and backend checks.” |
| 1:30–2:10 | Run `./scripts/demo.sh traffic --invoice-version v2 --rounds 40`; show Grafana | “These are real client requests. The charts show request volume/rate, latency, errors, and version request share. Consumer registration is separate from measured traffic; equal traffic here comes from the workload.” |
| 2:10–2:40 | Protected restore decision and `./scripts/demo.sh status` | “Restoring v1 alone is blocked because it removes supported v2. The host runner verifies actual runtime identity. Recovery is explicit and tested; fixed-port replacement has downtime.” |

The blocked decision may display a stale-evidence banner because later migration/publication advanced the registry epoch. That is correct: it is historical evidence from the prepared sequence. Do not present it as a newly evaluated decision or rerun old evidence to imply a current ALLOW. Use the original scenario's linked Pact report to show invoice failure; after migration, invoice's retired v1 contract is no longer required.

Zero errors during normal live traffic is an observed result. For a separate view of intentional errors and latency, prepare the [monitoring sandbox](monitoring.md); its metrics are independent of this activated provider. Do not inject faults or stop the provider during this short presentation.

## Reproduce the full proof

`./scripts/verify.sh` builds and executes the complete sequence in a new disposable installation, including actual unsafe-release blocking, observed activation, migration, stale-claim rejection, stopped/interrupted-provider recovery, database and monitoring outages, and client traffic during a control-plane outage. It does not disturb the prepared demo. See [verified results](../outputs/PORTFOLIO_RESULTS.md) and the [longer runbook](demo.md) for evidence and individual commands.
