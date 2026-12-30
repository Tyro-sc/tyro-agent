# Stage 1: Build GraalVM native executable (Spring Boot 4.x requires GraalVM 25+)
FROM ghcr.io/graalvm/native-image-community:25 AS builder

WORKDIR /build

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src src
RUN ./mvnw -B -Pnative -DskipTests native:compile

# Stage 2: Minimal runtime image (includes CA certs and /bin/sh for optional command dispatch)
FROM debian:bookworm-slim

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home --shell /bin/sh agent \
    && mkdir -p /workspace \
    && chown -R agent:agent /workspace

COPY --from=builder /build/target/tyro-agent /app/tyro-agent

WORKDIR /workspace
USER agent

ENTRYPOINT ["/app/tyro-agent"]
