# Nexus research and scope

The strongest MVP combines structural API analysis with real consumer verification and a release policy. A registry alone would be ordinary CRUD; an isolated diff screen would mostly showcase an existing library. Connecting immutable API revisions, registered dependencies, test evidence, and a blocked deployment makes the platform engineering work visible.

Research date: November 28, 2026. Upstream capabilities below come from primary documentation. Architecture choices are recommendations for Nexus. Exact package combinations remain subject to the first implementation spike.

## Existing solutions and what to reuse

| Solution | Relevant capability | Nexus decision |
| --- | --- | --- |
| oasdiff | OpenAPI diff, breaking-change analysis, changelogs, structured output, rule identifiers | Reuse as the comparison engine. Own integration, policy, persistence, and presentation. |
| OpenAPITools openapi-diff | Java library and Maven plugin, OpenAPI 3.0 comparison, multiple report formats | Fallback if oasdiff packaging is disproportionately difficult. Implement one engine only. |
| Pact JVM | Consumer-generated contracts and provider HTTP verification | Reuse local contract files and the verifier. Do not invent a contract language. |
| Pact Broker | Contract sharing, verification matrix, environment/deployment records | Defer for this single-repository local workflow. |
| Kong Gateway | Runtime services, routes, consumers, and declarative configuration | Learn its separation of concerns; defer installing it. Explicit sample-provider paths meet MVP routing needs. |
| Apicurio Registry | Existing artifact/version registry with validity, compatibility, and integrity rules | A serious alternative for an operational registry. Building a small domain-specific registry here is intentional portfolio work; adding Apicurio would duplicate persistence and UI responsibilities. |
| OpenAPI Generator | SDK generation from an API definition | Generate one Java management client; add a small handwritten integration example. |
| Micrometer, Prometheus, Grafana | Instrumentation, metrics collection, dashboards | Reuse all three; do not build a time-series database or a charting platform. |

oasdiff provides machine-readable results and separates full diffs, changelogs, and breaking changes. The Java alternative offers easier in-process integration but its README documents OpenAPI 3.0; parser acceptance must not be confused with complete support for newer dialects. [oasdiff](https://github.com/oasdiff/oasdiff), [openapi-diff](https://github.com/OpenAPITools/openapi-diff/blob/master/README.md).

Kong's DB-less mode can run from declarative configuration, but integrating its Admin API would add route synchronization and a second release-state owner. Nexus can demonstrate explicit version coexistence without that additional boundary. [Kong entities](https://developer.konghq.com/gateway/entities/), [DB-less configuration](https://developer.konghq.com/gateway/db-less-mode/).

Apicurio already supports storing and governing API artifacts, including OpenAPI. Its current documentation describes operation/schema compatibility checks; old claims that OpenAPI compatibility is universally unsupported there would be misleading. This overlap is a reason to keep Nexus's registry small and emphasize consumer evidence and release decisions. [Apicurio overview](https://www.apicur.io/registry/), [compatibility documentation](https://www.apicur.io/registry/docs/apicurio-registry/3.4.x/getting-started/assembly-registry-compatibility-modes.html).

## Compatibility is directional and conditional

The question is whether consumers of the old API can still communicate with the proposed provider. Request constraints and response guarantees move in different directions.

| Change | Interpretation for the MVP |
| --- | --- |
| Remove operation | Breaking for callers of that operation. |
| Add required request parameter or body property | Breaking because previously valid requests may fail. |
| Remove required response property | Breaking because promised data can disappear. |
| Change response property from string to integer | Breaking for consumers expecting a string. |
| Add endpoint or optional request property | Normally compatible within the supported schema model. |
| Remove optional response property | Retain as a visible finding; a real consumer may rely on it even if the structural engine gives it low severity. |
| Narrow accepted request enum | Breaking for requests containing the removed value. |
| Widen possible response enum | Can break closed-enum clients. Test the selected engine and SDK behavior explicitly. |

oasdiff has distinct rules for required and optional response-property removal. Some explanatory text on rule pages disagrees about severity. Nexus must lock its policy to tested results from a pinned binary, retain the native rule/severity, and avoid silently changing outcomes during an upgrade. [Required response removal](https://www.oasdiff.com/checks/response-required-property-removed), [optional response removal](https://www.oasdiff.com/checks/response-optional-property-removed), [response enum expansion](https://www.oasdiff.com/checks/response-property-enum-value-added).

The headline demonstration therefore removes a field listed in the old response schema's `required` array. A separate optional-field case demonstrates why consumer contracts add information.

oasdiff can relax removal findings after deprecation or sunset. Nexus's supported lines must retain their guarantees throughout deprecation, so the proposed gate uses an explicit normalization policy and rejects sunset/stability extensions that could bypass checks. The original specs remain immutable. [oasdiff deprecation semantics](https://github.com/oasdiff/oasdiff/blob/main/docs/DEPRECATION.md).

The platform should say “no blocking changes detected under policy X,” rather than claim to prove all downstream applications safe. Unknown consumers, untested interactions, undocumented behavior, authentication changes, timing, and business semantics can escape a structural comparison.

## Input support and engine integration

Use OpenAPI 3.0.3/3.0.4 for the MVP's supported profile. Newer OpenAPI specifications exist; choosing 3.0 is a deliberate interoperability constraint, not a statement about the latest standard. oasdiff supports 3.1 but documents remaining limitations, including certain reference constructs. Broader dialect support adds little to the flagship demonstration. [OpenAPI versions](https://spec.openapis.org/oas/), [oasdiff 3.1 support](https://github.com/oasdiff/oasdiff/blob/main/docs/OPENAPI-31.md).

Accept self-contained JSON/YAML uploads, object/array/scalar schemas, required properties, enums, nullable properties, and internal fragment references. Defer external references, callbacks, polymorphic composition, recursive schemas, XML, and asynchronous APIs. Unsupported constructs receive an explicit error, never a compatibility pass. Final supported constructs and limits become an executable fixture matrix.

Run explicit validation before comparison: loading a document is insufficient. Use changelog JSON for breaking and informational findings. Keep a small `CompatibilityEngine` interface around invocation and normalization, without building an extensible plugin framework. [Validation behavior](https://github.com/oasdiff/oasdiff/blob/main/docs/ERRORS.md), [breaking changes and changelog](https://github.com/oasdiff/oasdiff/blob/main/docs/BREAKING-CHANGES.md).

Ship one pinned oasdiff binary inside the backend image. This adds a subprocess boundary but avoids another permanent service, network RPC, or Docker socket in the application. The first spike must prove ARM64/AMD64 packaging, output parsing, failure handling, and deterministic fixture outcomes.

External references are enabled by default in the documented CLI. Explicitly disable them with `--allow-external-refs=false`, precheck uploaded references, and test that neither files nor network resources are read. Do not use hosted comparisons or `--open`. [External reference controls](https://github.com/oasdiff/oasdiff/blob/main/docs/EXTERNAL-REFS.md).

## Contract testing without a Broker

Pact tests must exercise the actual consumer client and its response handling against a mock provider. The resulting contract is replayed against the actual candidate HTTP application, including serialization and validation. Generating Pact files from OpenAPI would miss the consumer's independent expectations. [How Pact works](https://docs.pact.io/getting_started/how_pact_works), [Pact FAQ](https://docs.pact.io/faq).

The JVM verifier can load local contract files with `@PactFolder`. Use a separate JUnit 5 module against a running provider, which reduces coupling to Spring-specific test integrations. Pact's documented stable JVM line requires JDK 17+, but the support table does not establish testing on every newer LTS. Proving Java 25 compatibility is a release-blocking spike task; Java 21 is the planned fallback, also tested explicitly. [JUnit provider verification](https://docs.pact.io/implementation_guides/jvm/provider/junit5), [JVM support table](https://docs.pact.io/implementation_guides/jvm/readme), [Spring integration](https://docs.pact.io/implementation_guides/jvm/provider/spring6).

Pact Broker's `can-i-deploy` uses its verification matrix and environment records. Nexus's local gate is its own policy, not an implementation of that command. Broker distribution, branches, webhooks, and environment matrices are unnecessary for two consumer examples developed together. [Broker overview](https://docs.pact.io/pact_broker/overview), [can-i-deploy](https://docs.pact.io/pact_broker/can_i_deploy).

Keep functional provider tests separate. Pact verifies selected interactions, not every side effect or business rule. [Contract and functional tests](https://docs.pact.io/consumer/contract_tests_not_functional_tests).

## Technology decisions

| Area | Recommended baseline | Reason and tradeoff |
| --- | --- | --- |
| Java and Spring | Temurin 25 LTS, supported Spring Boot 4.1.x | Enterprise Java demonstration; conventional MVC and transaction model. Validate Pact/JUnit/Jackson combinations early. |
| Build | Maven Wrapper and Boot BOM | Familiar reproducible Java build; avoid two build systems. |
| Persistence | PostgreSQL 17, Flyway, Spring Data JPA | Durable evidence and transactional constraints; no separate document database. |
| UI | React/TypeScript/Vite | Client-side dashboard without an SSR or SEO requirement. |
| SDK | OpenAPI Generator Java `native` library | Standard Java HTTP client; independent SDK generation rather than handwritten transport code. |
| Metrics | Actuator/Micrometer, Prometheus, Grafana | Covers volume, errors, latency, and version adoption with little custom monitoring code. |
| Local runtime | Docker Compose | Reproducible local services without Kubernetes or cloud costs. |

Keep dependency management scoped to modules: Boot 4.1 manages JUnit 6, so its BOM must not silently replace the tested JUnit 5 dependency set in the standalone Pact consumer/verifier modules. Changing the JDK alone would not resolve that mismatch. [Boot dependency coordinates](https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html).

Temurin lists Java 25 and 21 as LTS choices. Spring Boot 4.1.3 documentation supports Java 17–27; its support metadata is the appropriate place to recheck the minor line before implementation. Avoid selecting an obsolete line simply because a tutorial uses it. [Temurin support](https://adoptium.net/support/), [Boot 4.1 requirements](https://docs.spring.io/spring-boot/4.1/system-requirements.html), [Spring support metadata](https://api.spring.io/projects/spring-boot/generations).

PostgreSQL 17 remains supported through November 2029. Use a current patch and pin the image; Flyway's PostgreSQL support has a separate database module. [PostgreSQL version policy](https://www.postgresql.org/support/versioning/), [Flyway PostgreSQL](https://documentation.red-gate.com/flyway/reference/database-driver-reference/postgresql-database).

React documents a Vite-based application setup. Serve the static production build through Nexus so the complete demo does not need a separate UI server; retain Vite for development. [React guidance](https://react.dev/learn/build-a-react-app-from-scratch), [Vite](https://vite.dev/guide/).

Generate a Java client for Nexus's management API and run a real example that registers an API revision and retrieves its report. Keep generated files separate from handwritten examples, pin options, and test error handling. Unknown-property and enum behavior must be configured explicitly. A second SDK language and custom generator templates are deferred. [Java generator](https://openapi-generator.tech/docs/generators/java/), [build plugins](https://openapi-generator.tech/docs/plugins/).

Micrometer/Actuator can expose Prometheus metrics. Instrument the reference provider as well as Nexus. OpenTelemetry tracing is a later extension; its Java agent is a documented starting point if tracing becomes useful. [Boot metrics](https://docs.spring.io/spring-boot/reference/actuator/metrics.html), [OpenTelemetry Spring guidance](https://opentelemetry.io/docs/zero-code/java/spring-boot-starter/).

Use real PostgreSQL in integration tests through Testcontainers. Compose health checks must establish readiness; container startup order alone does not. [Testcontainers guide](https://testcontainers.com/guides/testing-spring-boot-rest-api-using-testcontainers/), [Compose startup](https://docs.docker.com/compose/how-tos/startup-order/).

## Essential work and deliberate cuts

Build the registry's domain model, consumer bindings, normalized reports, conservative impact mapping, immutable verification evidence, release policy, lifecycle rules, UI, migration templates, and local demonstration. These are the parts that demonstrate the user's engineering judgment.

Reuse comparison semantics, contract matching, client generation, database migrations, metrics storage, and dashboard rendering. Do not create a custom schema diff algorithm, contract DSL, generic proxy, or metrics store.

Defer the following until the complete acceptance scenario works:

- Dynamic routes, weighted canaries, per-consumer routing, and zero-downtime rollback.
- Pact Broker, multiple deployment environments, and a generalized pipeline runner.
- Kubernetes, OCI deployment, service discovery, queues, and distributed workers.
- OpenTelemetry collector/trace backend and a custom React metrics dashboard.
- Multi-tenancy, enterprise identity, billing, quotas, notifications, and remote integrations.
- AI migration advice, automated source rewrites, and broad OpenAPI dialect support.

If effort grows, cut visual polish and extra charts before cutting real contract verification, immutable evidence, or the unsafe-release test. Those three give the project credibility.

## Limitations and risks

| Risk | Plan |
| --- | --- |
| Dependency mismatch | Prove Spring, Java, stable Pact, JUnit, generator, and JSON dependencies in chunk 1. |
| Spec does not describe runtime | Verify HTTP behavior with Pact and provider integration tests; demonstrate an unchanged-spec runtime regression. |
| False confidence about consumers | Distinguish potential impact, verified contract failure, verified interactions passed, and missing evidence. |
| Stale approval | Bind evidence to artifacts, behavior configuration, specs, normalization, contracts, supported baselines, registration revision, tool versions, and policy. Recheck before activation. |
| Hostile specification | Reject external references and unsupported constructs; limit parsing/process work; fail closed. |
| Scope expansion | Keep the control plane outside request routing and use only one fixed local release target. |
| Metrics imply too much | Traffic share is observed requests; registered adoption is declared consumer state. Show both accurately. |
| Local hardware variability | Measure startup and performance on stated hardware; do not promise enterprise throughput. |

Untrusted URL fetching creates SSRF risk; avoiding URL imports and remote reference resolution removes an unnecessary attack surface. [OWASP SSRF guidance](https://api-security.owasp.org/editions/2023/en/0xa7-server-side-request-forgery/).

## Licenses and version locking

oasdiff, openapi-diff, Pact JVM, and OpenAPI Generator publish Apache-2.0 licenses; Pact Broker publishes MIT. Apicurio also identifies Apache-2.0. Use upstream license files and retain relevant notices when the dependency graph is pinned. [Pact JVM license](https://github.com/pact-foundation/pact-jvm/blob/master/LICENSE), [Pact Broker license](https://github.com/pact-foundation/pact_broker/blob/master/LICENSE.txt), [OpenAPI Generator license](https://github.com/OpenAPITools/openapi-generator/blob/master/LICENSE).

Grafana OSS is AGPLv3; record it accurately as a separate, unmodified container dependency. PostgreSQL has its own permissive license. A Kong deployment would require checking the selected edition and plugins, rather than assuming all branded features share the core license. [Grafana OSS](https://grafana.com/grafana/download?edition=oss), [PostgreSQL license](https://www.postgresql.org/about/licence/), [Kong core license](https://github.com/Kong/kong/blob/master/LICENSE).

Before locking dependencies, record exact versions, source URLs, licenses, image digests or binary checksums, CPU architectures, and known compatibility findings. Use no floating `latest` tags. Downloading public dependencies is permitted; uploading project code/specifications, publishing artifacts, and Git write operations remain prohibited.
