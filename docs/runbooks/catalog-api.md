# API pública de catálogo · Issue #13

Implementa consulta paginada, ficha, alternativas, filtros, precios y stock en vivo,
exportación de build y perfil público de marca. Los contratos complementarios están
en `docs/api/catalog.yaml`.

## Configuración

Configurar PostgreSQL mediante `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`
y `SPRING_DATASOURCE_PASSWORD`. Definir `ECOSHOP_DEMO_COUNTRY` y
`ECOSHOP_DEMO_CURRENCY` para el país y moneda de la demo. Configurar
`ECOSHOP_BUILD_KEY` como secreto del servidor y del proceso de build. Enviar su valor
en `X-Build-Key` solo a `/api/v1/catalog/export`. No incluirlo en el frontend.

El catálogo necesita productos, precios y stock de la carga de catálogo. Las
huellas y alternativas requieren datos de impacto publicados. Si faltan huellas,
se devuelven valores nulos y no se generan alternativas por impacto.

## Validación

Desde `backend/` con JDK 25, ejecutar `./mvnw test` en Linux o
`.\mvnw.cmd test` en PowerShell. Las pruebas de integración usan PostgreSQL mediante
Testcontainers y requieren Docker. Sin Docker esas pruebas se omiten.

El YAML es complementario. Su incorporación a `docs/api/openapi.yaml` queda pendiente
de coordinación con el responsable del contrato compartido.
