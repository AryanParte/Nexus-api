# Java management SDK

The `dev.nexus:nexus-management-sdk:0.1.0-SNAPSHOT` artifact provides generated clients and models for the management API. The standalone `examples/sdk-usage` module depends only on this SDK artifact. Neither module inherits Spring Boot dependencies or imports backend classes.

The SDK is generated during Maven `generate-sources` from the single contract, `api/nexus.openapi.json`. Generated Java files stay in `sdk/java/target/generated-sdk/src/main/java`; the resulting jar contains them together with the small handwritten `NexusClients` configuration/error helpers. Do not edit generated files. Nothing is published to a package registry.

## Build and run

Bootstrap the pinned host tools once, with Docker running for full application verification:

```sh
python3 scripts/bootstrap-local.py
./scripts/mvn-local.sh -pl sdk/java,examples/sdk-usage -am clean verify
```

This focused build generates the SDK, runs its transport tests against a local HTTP fixture, and packages the independent example. It does not need a running Nexus backend. Output:

```text
sdk/java/target/nexus-management-sdk-0.1.0-SNAPSHOT.jar
examples/sdk-usage/target/sdk-usage-0.1.0-SNAPSHOT.jar
examples/sdk-usage/target/lib/       SDK and runtime dependencies
```

To run the example against your own local instance:

```sh
./scripts/dev.sh up
./scripts/sdk-example.sh
```

Optional arguments choose a different base URL and report destination:

```sh
./scripts/sdk-example.sh http://127.0.0.1:9080/api/v1 work/my-sdk-result.json
```

The example **writes a fresh draft API**, two specifications, a consumer/binding, analyses, and a blocked decision on each run. It does not publish an API or activate a provider. These registry writes invalidate outstanding release evidence under the global epoch policy; use the disposable full verifier when you want to preserve your workspace registry. A held release reservation rejects these writes. There is no automatic registry cleanup endpoint.

The example prints structural BLOCK findings, release BLOCK reasons, and expected HTTP 400/403/404/409 handling. A JSON result includes full reports and resource IDs. It fails with a nonzero exit if behavior differs and removes a previous result before running. Its provider image/configuration are deliberate placeholders with no verified runtime evidence; it must never receive ALLOW. The example expects the runner boundary to be enabled by `dev.sh`, but does not read or send the runner credential.

For full acceptance with a disposable database/provider and real Pact checks:

```sh
./scripts/verify-phase9.sh
```

That command tests all modules and the frontend, validates the OpenAPI contract, proves deterministic generation, executes the Java example over real HTTP, checks persisted results after container recreation, repeats the real Pact release checks, exercises database recovery, and cleans its own disposable resources. Reports live under `work/evidence/phase8/<run>/`.

## Use the client

```java
import dev.nexus.sdk.NexusClients;
import dev.nexus.sdk.generated.api.RegistryApi;
import dev.nexus.sdk.generated.api.CompatibilityApi;
import dev.nexus.sdk.generated.model.*;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

var client = NexusClients.management(URI.create("http://127.0.0.1:9080/api/v1"));
var registry = new RegistryApi(client);
var api = registry.createApi(NexusClients.MUTATION_HEADER,
    new ApiInput().name("my-orders").owner("platform").description("Orders API"));
var line = registry.createLine(api.getId(), NexusClients.MUTATION_HEADER,
    new LineInput().name("v1"));
var revision = registry.uploadRevision(line.getId(), NexusClients.MUTATION_HEADER,
    new SpecInput().label("1.0.0")
        .specification(Files.readString(Path.of("api/examples/orders-v1.json"))));
var report = new CompatibilityApi(client).createAnalysis(NexusClients.MUTATION_HEADER,
    new AnalysisInput().baselineRevisionId(revision.getId()).candidateRevisionId(revision.getId()));
System.out.println(report.getStructuralDecision());
```

Mutations explicitly take the `X-Nexus-Request` value (`NexusClients.MUTATION_HEADER`, equal to `"1"`). The generated native client sends JSON bytes with a fixed content length, satisfying the backend's mutation boundary, including non-ASCII request text. Browser CORS/authentication behavior is not part of this Java SDK.

| Client class | Operations |
| --- | --- |
| `RegistryApi` | APIs, version lines, revisions, consumers, bindings, and migration start |
| `CompatibilityApi` | Analyses, reports, native changelogs |
| `ContractsApi` | Immutable contracts and public verification attestations |
| `ReleasesApi` | Required contract selection, deprecation, decisions, attempts/events, deployment state |
| `RunnerApi` | Trusted evidence, claims, transitions, verified migration completion |

All are in `dev.nexus.sdk.generated.api`; models are in `.generated.model`. The OpenAPI `Consumer` model maps to `RegisteredConsumer` in Java to avoid a collision with `java.util.function.Consumer`. This is a generator configuration mapping; wire JSON is unchanged. API tags group operations without changing paths or operation IDs.

`...WithHttpInfo` variants retain HTTP status and response headers. For example, an identical revision upload returns 200 while a new upload returns 201. List operations expose bounded `limit`/`offset` arguments; there is no automatic pagination. Specification/Pact binary downloads return temporary `File` instances. Read and delete them when finished; the generator also attempts cleanup on process exit. JSON report downloads return typed models.

## Errors and conservative interpretation

```java
try {
    registry.getApi(java.util.UUID.randomUUID());
} catch (dev.nexus.sdk.generated.ApiException error) {
    int status = error.getCode();
    var problem = NexusClients.problem(error);
    System.out.println("HTTP " + status);
    problem.ifPresent(p -> System.out.println(p.getCode() + " request=" + p.getRequestId()));
    // Decide how to handle this failure; do not turn it into success.
}
```

`ApiException` preserves status, response body, `HttpHeaders`, and cause. `NexusClients.problem` returns an optional typed problem; proxy HTML, missing bodies, or transport errors are not fabricated into server problem responses. An exception with code 0 generally represents a local transport/serialization failure; inspect its cause. Generated missing-argument validation can also fail before any HTTP call, so a numeric code alone does not prove a server response occurred.

A successful HTTP status does not mean policy ALLOW: stored analysis failures can be HTTP 201, and both release ALLOW and BLOCK are HTTP 200. Check terminal analysis status and decision explicitly. Only the explicit `ReleaseDecision.DecisionEnum.ALLOW` value means eligible to claim; it never means activation completed. Unknown response fields are tolerated. Unknown enum values map to `UNKNOWN_DEFAULT_OPEN_API`, which must not be treated as ALLOW, ACTIVE, or successful completion. The example and tests use explicit comparisons.

There is no application-level automatic retry. An interrupted mutation may have reached the server. Reuse the same idempotency IDs/payloads where supported, inspect current state, and follow [release recovery](releases.md). Do not blindly retry registrations, change a transition payload under the same attempt, or assume a request timeout released a reservation.

## Timeouts and runner credentials

`NexusClients.management` requires an absolute HTTP(S) URI ending exactly in `/api/v1`, without user information, query, fragment, or trailing slash. It configures a three-second connection timeout and a 60-second request timeout; an overload accepts positive `Duration` values. Redirect following is disabled. Configure an `ApiClient` before constructing API groups, because generated API instances capture its settings at construction.

The native generator does not inject API-key security credentials automatically. For an explicitly trusted local runner, use a separate client:

```java
var runnerClient = NexusClients.runner(baseUri, privateToken);
var runner = new dev.nexus.sdk.generated.api.RunnerApi(runnerClient);
```

Pass the token from a private caller-controlled source. This helper does not read `.env`, change the process environment, or log the token. It attaches `X-Nexus-Runner` only to `/api/v1/runner/` requests on the configured scheme/authority. Redirects are disabled; changing that destination fails before credential transmission. General registry calls on the same client do not receive the runner token. Prefer separate management/runner clients and do not override their HTTP builder/interceptor after configuration. An explicit trusted caller can still construct raw clients or custom headers; this is credential-handling guidance, not a sandbox.

The helper accepts the private generated credential format and validates header-safe characters. Local Nexus remains a single-developer service; an HTTPS-capable client does not add public-host security to the backend. Runner observations remain trusted attestations, as documented in [releases.md](releases.md).

## Deterministic regeneration and independent reuse

```sh
python3 scripts/generate-sdk.py
python3 scripts/generate-sdk.py --check
```

`--check` generates three clean trees, compares the path set and SHA-256 of every Java source, and writes `sdk/java/target/regeneration-evidence.json`. It removes any old evidence before work and rejects changed inputs. There are no Git commands. Full acceptance also compares this inventory against the SDK sources actually compiled in the clean reactor build. Default build and regeneration use the same pinned Maven configuration.

The generator is OpenAPI Generator **7.28.0**, `java`/`native`, with hidden timestamps, Jakarta annotations, Jackson 2, `java8` date mappings, unknown enum fallback, tolerant additional response fields, and no nullable-wrapper dependency. The independently pinned runtime uses Jackson 2.21.8, Jackson annotations 2.21, and Jakarta annotations 3.0.0. JUnit 5.12.2 is test-only. Java 25 is the verified compiler/runtime. Only Java supporting files are generated; build configuration and handwritten helpers stay outside generated output.

For another local Maven project, install just this SDK into the workspace-local Maven cache:

```sh
./scripts/mvn-local.sh -f sdk/java/pom.xml install
```

Then use the same cache with this dependency:

```xml
<dependency>
  <groupId>dev.nexus</groupId>
  <artifactId>nexus-management-sdk</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

This is a local Maven installation, not remote publication. The supplied standalone example already proves reuse with only that dependency, using reactor packaging instead of requiring installation. Its runtime classpath contains no backend, Spring, or Pact jars. SDK semantic-versioning guarantees, other language clients, and hosted package distribution are outside this MVP phase.
