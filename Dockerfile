FROM scratch AS artifact
COPY target/ecommerce-devops-0.0.1-SNAPSHOT.jar /app/app.jar

FROM eclipse-temurin:17-jre-jammy AS runtime
WORKDIR /app
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
COPY --from=artifact --chown=10001:10001 /app/app.jar app.jar
USER 10001
ARG BUILD_REF=local
LABEL org.opencontainers.image.revision="${BUILD_REF}"
EXPOSE 8080 8081
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl --fail --silent http://127.0.0.1:8081/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
