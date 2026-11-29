# Registry management API

Phase 3 adds API identities, version lines, immutable OpenAPI revisions, consumer identities, and line bindings. The machine-readable contract is `api/nexus.openapi.json`. The functional registry/upload interface is available in Phase 8; see [interface.md](interface.md).

Use `http://localhost:9080/api/v1`. Mutations require `Content-Type: application/json`, `X-Nexus-Request: 1`, and a known Content-Length. Browser origins must match the local allowlist. curl sets the length when using `--data-binary @file`. The whole request defaults to 1 MiB; JSON escaping counts toward this limit, so a document near the limit may require a larger configured request ceiling (document maximum remains 1 MiB).

## Resource operations

| Method and path | Behavior |
| --- | --- |
| POST /apis; GET /apis | Register and list APIs |
| GET /apis/{id}; PATCH /apis/{id} | Read API; change description/owner using expectedRevision |
| POST /apis/{apiId}/lines; GET /apis/{apiId}/lines | Register/list named version lines |
| GET /lines/{id} | Read lifecycle status and revision counter |
| POST /lines/{lineId}/revisions | Validate and register immutable specification |
| GET /lines/{lineId}/revisions | List revision metadata without document bodies |
| GET /revisions/{id}; GET /revisions/{id}/content | Read metadata; download original UTF-8 bytes with SHA-256 ETag |
| POST /consumers; GET /consumers; GET /consumers/{id} | Register/list/read consumers |
| POST /bindings; GET /bindings/{id} | Bind a consumer to a version line; read binding |
| GET /lines/{lineId}/bindings | List every registered binding, including migrating consumers |
| PATCH /bindings/{id}/status | Begin migration with ACTIVE → MIGRATING and expectedRevision |

Lists return arrays, sorted by UUID, with `limit` (1–100, default 50) and `offset` (0–10000, default 0). This bounded offset interface is intended for the small local registry; it is not a stable snapshot under concurrent inserts. Responses use snake_case metadata fields; mutation bodies use the documented camelCase input fields.

Creation returns 201. Repeating the same line, label, and exact specification bytes returns 200 with the existing revision ID. Reusing a label for different bytes or reusing bytes under another label returns 409. A whitespace change changes the SHA-256. Revision content, label, hash, and identity cannot be updated or deleted; PostgreSQL enforces immutability with a trigger, in addition to the absence of mutation routes.

## Example

Register an API:

```sh
curl --fail-with-body http://localhost:9080/api/v1/apis \
  -H 'X-Nexus-Request: 1' -H 'Content-Type: application/json' \
  --data '{"name":"orders","description":"Order service","owner":"platform"}'
```

Use its returned ID:

```sh
curl --fail-with-body http://localhost:9080/api/v1/apis/API_ID/lines \
  -H 'X-Nexus-Request: 1' -H 'Content-Type: application/json' --data '{"name":"v1"}'
```

Prepare the upload wrapper without manually escaping the document:

```sh
python3 - <<'PY'
import json
from pathlib import Path
Path('work/orders-upload.json').write_text(json.dumps({
    'label': '1.0.0', 'specification': Path('api/examples/orders-v1.json').read_text()
}))
PY
curl --fail-with-body http://localhost:9080/api/v1/lines/LINE_ID/revisions \
  -H 'X-Nexus-Request: 1' -H 'Content-Type: application/json' \
  --data-binary @work/orders-upload.json
```

Read `/revisions/REVISION_ID/content` to retrieve the original document. Register a consumer with `{"name":"invoice","owner":"finance"}`, then POST `/bindings` with `{"consumerId":"CONSUMER_ID","lineId":"LINE_ID"}`. Start migration using PATCH `/bindings/BINDING_ID/status` with `{"status":"MIGRATING","expectedRevision":0}`. The old-line binding remains protected.

## Validation and lifecycle

Uploads use the verified Phase 1 profile and pinned oasdiff 1.41.0. Supported inputs are self-contained OpenAPI 3.0.3/3.0.4 JSON/YAML with the restricted REST/JSON schema profile. External references, recursive/composed schemas, unsupported dialects, duplicate keys, malformed documents, and policy-bypass annotations are rejected before persistence. Original bytes are stored; normalization applies only to validation copies.

The promoted adapter currently validates a document by comparing it with itself, reusing its verified version checks, semantic validation, process/output limits, and cleanup. This deliberately duplicates validation work; Phase 4 can extract a dedicated validation operation while retaining the same guards. At most two validation requests run simultaneously. No database transaction is held while the external validator runs. Engine failure produces 503 and never stores a revision. No analysis result or release authorization is exposed by this phase.

New lines are DRAFT and uploads are candidates. Phase 6 activates or retires lines only through the fenced release workflow; deprecation preserves support. Consumer contracts/builds are immutable and selected explicitly; migration completion requires target evidence in the confirmed active deployment. Registration cannot bypass those checks. See [release policy](releases.md) for lifecycle endpoints and [contracts](contracts.md) for Pact expectations.

API metadata and binding state updates require the last observed `expectedRevision`. A stale value produces 409; omitting it produces 400. Transactions couple changes and audit events. API/line/consumer names and binding pairs have database uniqueness constraints; foreign keys prevent orphan records. Uploads serialize on the line row to make retries deterministic. Audit events remain internal; no audit browsing API is claimed.

## Errors and verification

Problem responses carry `code`, `detail`, and `requestId`. Main outcomes are 400 invalid request/page, 404 missing resource, 409 duplicate/conflicting/stale state, 411 unknown-length mutation, 413 request/document too large, 422 invalid/unsupported specification, and 503 validator busy/unavailable or database unavailable. Infrastructure errors never imply a valid specification.

Run `python3 scripts/bootstrap-local.py`, then `./scripts/verify-phase3.sh` with Docker running. Tests exercise real PostgreSQL/Flyway, exact bytes and hashes, immutable database records, invalid/unsupported documents, duplicate registration, concurrent optimistic updates, consumer migration guards, restart persistence, and unavailable validation. The isolated Compose scenario repeats registration/download and verifies the specification survives container recreation, then checks database outage/recovery and the browser shell. Only the test project's disposable resources are deleted.
