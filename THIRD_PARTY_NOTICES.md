# Third-party components

Nexus reuses the following projects. Their authors retain their copyrights and licenses. Version/checksum pins live in the Maven POMs, npm lockfiles, `tools/toolchain-lock.json`, and `infra/images.lock.json`. This source repository does not vendor dependency jars, generated SDK sources, Node modules, downloaded tools, or container images. Build outputs and downloaded distributions contain additional notices that should be retained with those artifacts.

| Component | Role | Upstream license/source |
| --- | --- | --- |
| Spring Boot / Spring Framework | Control plane and provider | [Apache-2.0](https://github.com/spring-projects/spring-boot/blob/main/LICENSE.txt) |
| Micrometer | Metrics instrumentation | [Apache-2.0](https://github.com/micrometer-metrics/micrometer/blob/main/LICENSE) |
| oasdiff | Structural compatibility engine | [Apache-2.0](https://github.com/oasdiff/oasdiff/blob/main/LICENSE) |
| Pact JVM | Real consumer/provider verification | [Apache-2.0](https://github.com/pact-foundation/pact-jvm/blob/master/LICENSE) |
| OpenAPI Generator | Java management client generation | [Apache-2.0](https://github.com/OpenAPITools/openapi-generator/blob/master/LICENSE) |
| Swagger Parser | OpenAPI parsing | [Apache-2.0](https://github.com/swagger-api/swagger-parser/blob/master/LICENSE) |
| Jackson | JSON serialization/parsing | [Apache-2.0](https://github.com/FasterXML/jackson-databind/blob/2.x/LICENSE) |
| Flyway Community | PostgreSQL migrations | [Apache-2.0](https://github.com/flyway/flyway/blob/main/LICENSE.txt) |
| PostgreSQL | Persistent registry/evidence | [PostgreSQL License](https://www.postgresql.org/about/licence/) |
| PostgreSQL JDBC | Database transport | [BSD-2-Clause](https://github.com/pgjdbc/pgjdbc/blob/master/LICENSE) |
| Prometheus | Local metrics storage/query | [Apache-2.0](https://prometheus.io/docs/introduction/faq/#what-license-is-prometheus-released-under) |
| Grafana OSS | Separate local dashboard service | [AGPLv3](https://grafana.com/licensing/) |
| React / React DOM | Management interface | [MIT](https://github.com/facebook/react/blob/main/LICENSE) |
| Vite / Vitest | Web build and tests | [MIT](https://github.com/vitejs/vite/blob/main/LICENSE), [Vitest license](https://github.com/vitest-dev/vitest/blob/main/LICENSE.md) |
| TypeScript | Web type checking | [Apache-2.0](https://github.com/microsoft/TypeScript/blob/main/LICENSE.txt) |
| Playwright | Browser acceptance driver | [Apache-2.0](https://github.com/microsoft/playwright/blob/main/LICENSE); browser distributions carry their own notices |
| Testcontainers | PostgreSQL integration tests | [MIT](https://github.com/testcontainers/testcontainers-java/blob/main/LICENSE) |
| JUnit | JVM tests | [EPL-2.0](https://github.com/junit-team/junit-framework/blob/main/LICENSE.md) |
| Apache Maven / Maven Wrapper | JVM build tooling | [Apache-2.0](https://maven.apache.org/ref/current/maven-core/licenses.html); wrapper headers retained |
| Eclipse Temurin / OpenJDK | Java toolchain/runtime | [GPLv2 with Classpath Exception](https://openjdk.org/legal/gplv2+ce.html), plus bundled third-party notices under the downloaded JDK's legal directory |
| Node.js | Web build runtime | [MIT and bundled dependency notices](https://github.com/nodejs/node/blob/main/LICENSE) |
| actions/checkout | Optional manual CI checkout | [MIT](https://github.com/actions/checkout/blob/main/LICENSE) |

This is an inventory of principal dependencies, not a transitive SBOM or a license for third-party binaries. Container base distributions and their bundled packages retain their respective licenses. No third-party product endorses this project. Nexus uses unmodified Grafana OSS as a separate service; its dashboard definitions are maintained in this repository.

Original Nexus source has no project-wide redistribution license selected yet. Publishing the repository does not substitute for that owner decision. This notice records dependency attribution without assigning a license to the owner's original work.
