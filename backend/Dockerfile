# Multi-stage build for Dellivery NDR Rescue (Spring Boot 3.4, Java 21)
# Build context on Render: backend/ (rootDir: backend, dockerfilePath: ./Dockerfile)

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app

RUN apk add --no-cache maven

# Cache Maven dependencies first
COPY pom.xml ./
RUN mvn -B -q dependency:go-offline

# Copy source and build fat JAR (tests run in CI)
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# Non-root user for container hardening
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=build /app/target/*.jar /app/app.jar
RUN chown appuser:appgroup /app/app.jar

USER appuser

ENV SPRING_PROFILES_ACTIVE=prod
ENV PORT=8080
# Safe JVM defaults for 512 MB Render containers
ENV JAVA_TOOL_OPTIONS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=70.0 -XX:+UseSerialGC -Djava.security.egd=file:/dev/./urandom"

EXPOSE 8080

# Render uses /actuator/health (returns 200 UP or 503 DOWN)
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -qO- http://localhost:${PORT:-8080}/actuator/health | grep -q '"status":"UP"' || exit 1

ENTRYPOINT ["sh", "-c", "exec java -Dserver.port=${PORT:-8080} -jar /app/app.jar"]
