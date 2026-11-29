# All remote build/runtime inputs use immutable image digests.
FROM node:24.22.3-bookworm-slim@sha256:873f586f3794f52281bd039bf02c048a0be08fde619338f9941bad1eb6b34530 AS web-build
WORKDIR /workspace/web
COPY web/package.json web/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

# Only copy Maven's distribution; the old JDK in this image is never used.
FROM maven:3.9.11-eclipse-temurin-25@sha256:407c4423cec0cf2981055bc2c6c0dc211d9605b6669279b95997f2d1c7e91e2c AS maven-distribution

FROM eclipse-temurin:25.0.5.1_2-jdk-noble@sha256:c7eef3dfeb81468533ea48c67bddaa8c7ca916454259e4d0d734d12bcff8e125 AS backend-build
ARG TARGETARCH
ADD --checksum=sha256:96365453163118e6503eb71742643d9ee67f91aedbaadd1a1ce9c6213e3b71c7 https://github.com/oasdiff/oasdiff/releases/download/v1.41.0/oasdiff_1.41.0_linux_amd64.tar.gz /engine/amd64.tar.gz
ADD --checksum=sha256:8d4b8ddd467440885675db918e229ab8db330111c6428eb864e7eb766a7f4071 https://github.com/oasdiff/oasdiff/releases/download/v1.41.0/oasdiff_1.41.0_linux_arm64.tar.gz /engine/arm64.tar.gz
RUN mkdir /engine/bin && tar -xzf /engine/${TARGETARCH}.tar.gz -C /engine/bin oasdiff && chmod 755 /engine/bin/oasdiff
COPY --from=maven-distribution /usr/share/maven /opt/maven
WORKDIR /workspace
COPY backend/ backend/
COPY --from=web-build /workspace/web/dist/ web/dist/
COPY infra/ContainerHealthcheck.java infra/ContainerHealthcheck.java
RUN --mount=type=cache,target=/root/.m2 /opt/maven/bin/mvn -B -ntp -f backend/pom.xml -DskipTests package \
    && javac -d /healthcheck infra/ContainerHealthcheck.java

FROM eclipse-temurin:25.0.5.1_2-jre-noble@sha256:2ec98aa522c472deadfd2b7c5b39bca680e33ef522a53a72f10789bdf89a6bb5 AS runtime
WORKDIR /app
COPY --from=backend-build --chown=10001:10001 /workspace/backend/target/nexus-backend-0.1.0-SNAPSHOT.jar /app/nexus.jar
COPY --from=backend-build --chown=10001:10001 /healthcheck/ /app/healthcheck/
COPY --from=backend-build /engine/bin/oasdiff /usr/local/bin/oasdiff
USER 10001:10001
EXPOSE 9080
ENV NEXUS_BIND_ADDRESS=0.0.0.0 NEXUS_PORT=9080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70.0", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/nexus.jar"]
