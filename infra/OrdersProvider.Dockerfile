FROM eclipse-temurin:25.0.5.1_2-jre-noble@sha256:2ec98aa522c472deadfd2b7c5b39bca680e33ef522a53a72f10789bdf89a6bb5
WORKDIR /app
COPY orders-provider.jar /app/provider.jar
USER 10001:10001
ENV ORDERS_BIND_ADDRESS=0.0.0.0
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70.0","-jar","/app/provider.jar"]
