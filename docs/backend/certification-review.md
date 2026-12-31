# Revisión de certificaciones

Funcionalidad posterior a la demo del issue #14. Requiere los contratos de identidad y catálogo.

## Operación

- `POST /api/v1/brand/certifications` recibe un formulario multipart con `type`, `issuer`, `certificateNumber`, `validUntil` y `document`. La marca se resuelve desde la pertenencia del usuario autenticado. Si tiene varias marcas, se deniega la operación hasta definir su selección.
- `GET /api/v1/brand/certifications` lista las certificaciones propias.
- `GET /api/v1/admin/certifications?status=PENDING_REVIEW` y `GET /api/v1/admin/certifications/{id}` requieren PLATFORM_ADMIN.
- `PATCH /api/v1/admin/certifications/{id}/review` recibe `decision` (APPROVE o REJECT), correcciones opcionales de `issuer`, `certificate_number` y `valid_until`, `reason` y `explanation` cuando el motivo es OTHER.
- Las rutas `/api/v1/admin/certifications/{id}/document` y `/api/v1/brand/certifications/{id}/document` generan URLs firmadas por cinco minutos después de autorizar al solicitante.

## Configuración

Configurar `IMAGEKIT_PRIVATE_KEY` e `IMAGEKIT_URL_ENDPOINT` en el entorno del servidor. El servidor carga documentos privados en ImageKit y guarda solo sus referencias. `CERTIFICATION_MAX_FILE_SIZE` limita el archivo tanto en el multipart resolver como en el servicio (5 MiB por defecto). `CERTIFICATION_MAX_REQUEST_SIZE` limita la solicitud completa, incluido el overhead multipart (6 MiB por defecto); si se aumenta el límite del archivo, aumentar también el límite de solicitud para que quede por encima del archivo. El valor antiguo `CERTIFICATION_MAX_BYTES`, expresado en bytes, se conserva como fallback para `CERTIFICATION_MAX_FILE_SIZE`. Se aceptan PDF, PNG y JPEG según la cabecera binaria.

La tarea diaria vence certificaciones verificadas cuya fecha es anterior al día actual. Las decisiones se registran en el historial dentro de la transacción. Un archivo subido antes de un fallo de persistencia puede quedar huérfano en ImageKit y requiere limpieza operativa.

## Validación previa al despliegue

La suite automatizada verifica el esquema PostgreSQL/Flyway, el aislamiento entre marcas, la autorización administrativa, las decisiones concurrentes, el historial, la atomicidad de la revisión y la expiración. No sustituye una comprobación del proveedor.

Antes de habilitar la carga en un entorno desplegado, completar una validación manual con una cuenta de pruebas de ImageKit y credenciales de ese entorno:

1. Cargar un PDF, un PNG y un JPEG válidos; confirmar que la carga queda marcada como privada.
2. Confirmar que `fileId` y `filePath` devueltos corresponden a la ruta de la marca y se guardan en PostgreSQL.
3. Obtener la URL desde la API autenticada y confirmar que descarga el archivo antes de cinco minutos.
4. Confirmar que una URL expirada ya no permite descargarlo.
5. Comprobar que otra marca no puede obtener la URL y que el endpoint devuelve `Cache-Control: no-store`.

Registrar el resultado y el entorno en la validación del despliegue, sin incluir credenciales ni URLs firmadas. Si no se dispone de una cuenta de pruebas, la validación queda pendiente y la integración real con ImageKit no se considera demostrada.

No se habilita una operación para invalidar una certificación `VERIFIED`: los estados vigentes no definen esa transición y no se permite editar directamente la evidencia verificada.
