# syntax=docker/dockerfile:1

# ---- Build stage: compiles the application and splits the jar into cacheable layers ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Copy the build definition first, so dependencies are only downloaded again when it changes.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon dependencies --configuration runtimeClasspath > /dev/null

COPY src ./src
# Tests run in CI before the image is built (backend.yml), so they are not repeated here.
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon bootJar \
 && java -Djarmode=tools -jar build/libs/liftboard-api.jar extract --layers --destination extracted

# ---- Runtime stage: a small image with only a Java runtime and the application ----
FROM eclipse-temurin:21-jre-alpine AS runtime

# Run as an unprivileged user with a fixed id, never as root.
RUN addgroup -S -g 10001 liftboard && adduser -S -u 10001 -G liftboard -H liftboard
WORKDIR /app

# Layers that change least often go first, so a code-only change uploads a few megabytes.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER 10001:10001
# 8080 is the API. Health checks answer on 8081, which is deliberately not published anywhere.
EXPOSE 8080

# Size the heap from the container's memory limit and stop cleanly if memory runs out, so Docker
# restarts the container instead of leaving it half alive.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"

# Readiness covers the database connection. The worker overrides this check in Compose because it
# serves no HTTP.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=4 \
    CMD wget -q -O /dev/null http://127.0.0.1:8081/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-jar", "liftboard-api.jar"]
