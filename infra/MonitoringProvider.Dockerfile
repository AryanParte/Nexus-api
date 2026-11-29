FROM maven:3.9.11-eclipse-temurin-25@sha256:407c4423cec0cf2981055bc2c6c0dc211d9605b6669279b95997f2d1c7e91e2c AS maven-distribution
FROM eclipse-temurin:25.0.5.1_2-jdk-noble@sha256:c7eef3dfeb81468533ea48c67bddaa8c7ca916454259e4d0d734d12bcff8e125 AS build
COPY --from=maven-distribution /usr/share/maven /opt/maven
WORKDIR /build
COPY examples/orders-provider/pom.xml pom.xml
COPY examples/orders-provider/src src
COPY infra/ContainerHealthcheck.java ContainerHealthcheck.java
RUN --mount=type=cache,target=/root/.m2 /opt/maven/bin/mvn -B -ntp -DskipTests package && javac -d /healthcheck ContainerHealthcheck.java
FROM eclipse-temurin:25.0.5.1_2-jre-noble@sha256:2ec98aa522c472deadfd2b7c5b39bca680e33ef522a53a72f10789bdf89a6bb5
WORKDIR /app
COPY --from=build --chown=10001:10001 /build/target/orders-provider-0.1.0-SNAPSHOT.jar /app/provider.jar
COPY --from=build --chown=10001:10001 /healthcheck /app/healthcheck
USER 10001:10001
ENV ORDERS_BIND_ADDRESS=0.0.0.0
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70.0","-XX:+ExitOnOutOfMemoryError","-jar","/app/provider.jar"]
