# Revisión de certificaciones

Funcionalidad posterior a la demo del issue #14. Requiere los contratos de identidad y catálogo.

## Operación

- `POST /api/v1/brand/certifications` recibe un formulario multipart con `type`, `issuer`, `certificateNumber`, `validUntil` y `document`. La marca se resuelve desde la pertenencia del usuario autenticado. Si tiene varias marcas, se deniega la operación hasta definir su selección.
- `GET /api/v1/brand/certifications` lista las certificaciones propias.
- `GET /api/v1/admin/certifications?status=PENDING_REVIEW` y `GET /api/v1/admin/certifications/{id}` requieren PLATFORM_ADMIN.
- `PATCH /api/v1/admin/certifications/{id}/review` recibe `decision` (APPROVE o REJECT), correcciones opcionales de `issuer`, `certificate_number` y `valid_until`, `reason` y `explanation` cuando el motivo es OTHER.
- Las rutas `/api/v1/admin/certifications/{id}/document` y `/api/v1/brand/certifications/{id}/document` generan URLs firmadas por cinco minutos después de autorizar al solicitante.

## Configuración

Configurar `IMAGEKIT_PRIVATE_KEY` e `IMAGEKIT_URL_ENDPOINT` en el entorno del servidor. El servidor carga documentos privados en ImageKit y guarda solo sus referencias. `CERTIFICATION_MAX_BYTES` limita el tamaño de la carga. El límite multipart del servidor también debe admitir el tamaño configurado. Se aceptan PDF, PNG y JPEG según la cabecera binaria.

La tarea diaria vence certificaciones verificadas cuya fecha es anterior al día actual. Las decisiones se registran en el historial dentro de la transacción. Un archivo subido antes de un fallo de persistencia puede quedar huérfano en ImageKit y requiere limpieza operativa.

## Validación pendiente

Ejecutar las pruebas de integración con PostgreSQL y comprobar la carga privada y el acceso firmado en ImageKit. Falta acordar cómo representar una invalidación auditada de VERIFIED dentro de los estados vigentes antes de habilitar esa operación. No se permite editar directamente la evidencia verificada.
