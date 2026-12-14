# Native-only runtime (ARCHITECTURE §19.2). Build the executable first:
#   ./mvnw -Pnative native:compile
# then:
#   docker build -t ecoshop-backend .
FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/*
COPY target/backend /app/backend
ENV JAVA_TOOL_OPTIONS="-Xmx320m"
EXPOSE 8080
ENTRYPOINT ["/app/backend"]
