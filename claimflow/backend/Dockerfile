# syntax=docker/dockerfile:1.7
# Build context is the repository root (the contract lives outside backend/).

FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace/backend
COPY backend/mvnw backend/pom.xml ./
COPY backend/.mvn .mvn
COPY contract /workspace/contract
COPY backend/src src
RUN --mount=type=cache,target=/root/.m2 \
    chmod +x mvnw && ./mvnw -B -q package -DskipTests \
 && java -Djarmode=tools -jar target/claims-service-*.jar extract --layers --launcher --destination target/extracted

FROM eclipse-temurin:17-jre
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
# Layers ordered from least to most frequently changing, so code changes rebuild only the last layer.
COPY --from=build /workspace/backend/target/extracted/dependencies/ ./
COPY --from=build /workspace/backend/target/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/backend/target/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/backend/target/extracted/application/ ./
USER app
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
