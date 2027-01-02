# Build the GraalVM native executable inside the image so Render can deploy from source.
FROM ghcr.io/graalvm/native-image-community:25i4-25.0.4.1.1 AS builder
WORKDIR /workspace
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -Pnative -DskipTests native:compile

FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/*
COPY --from=builder /workspace/target/backend /app/backend
EXPOSE 8080
ENTRYPOINT ["/app/backend", "-Xmx320m"]
