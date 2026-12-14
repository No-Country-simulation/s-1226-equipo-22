# EcoShop backend

Base del servicio Java (issue #4): Spring Boot 4.1.3, Java 25, imagen nativa, Flyway solo SQL, PostgreSQL.

## Requisitos

- JDK 25 (para ejecutar pruebas y el perfil JVM de desarrollo)
- GraalVM Community 25 (solo para `./mvnw -Pnative native:compile`)
- Docker (PostgreSQL local) o una base Neon de desarrollo
- Maven Wrapper (`./mvnw`)

## Inicio local

1. Copia las variables de ejemplo (valores falsos; no subas un `.env` real):

   ```bash
   cp .env.example .env
   ```

2. Levanta PostgreSQL:

   ```bash
   docker compose up -d
   ```

   O apunta `SPRING_DATASOURCE_*` a Neon. El pool Hikari queda en máximo 5 conexiones y reintenta una vez al despertar la base.

3. Arranca la API:

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```

4. Comprueba:

   - `GET http://localhost:8080/health/live` — no toca la base
   - `GET http://localhost:8080/health/ready` — `SELECT 1`
   - Contrato: [`docs/api/openapi.yaml`](../docs/api/openapi.yaml) (`info.version: 1.0.0`)

## Migraciones

Flyway aplica `src/main/resources/db/migration/*.sql`. No hay generación ORM ni `ddl-auto`.

## Imagen nativa

```bash
./mvnw -Pnative native:compile
```

La misma imagen se usa en todos los entornos. El `Dockerfile` espera el binario Linux en `target/backend` y pasa `-Xmx320m` en el comando de arranque.
