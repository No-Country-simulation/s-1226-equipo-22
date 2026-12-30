# Contacto y correo transaccional

Funcionalidad posterior a la demo del issue #21. El cierre administrativo sirve de base para #26. La solicitud pública no envía correos automáticamente.

## Contrato

- `POST /api/v1/support/requests` recibe JSON con `name`, `email`, `message`, `country` opcional y `turnstile_token`. El cuerpo admite hasta 8 KiB.
- `GET /api/v1/admin/support-requests` requiere PLATFORM_ADMIN.
- `PATCH /api/v1/admin/support-requests/{id}` recibe `response` e `idempotency_key`. Cierra la solicitud y crea el evento de correo en la misma transacción. La respuesta debe excluir secretos y datos sensibles.

## Configuración

Definir `ECOSHOP_AGENT_TURNSTILE_SECRET` para verificar Turnstile y `SUPPORT_RATE_LIMIT_HMAC_KEY` con un secreto aleatorio independiente. Los límites configurables son `SUPPORT_IP_HOURLY_LIMIT` (5), `SUPPORT_IP_DAILY_LIMIT` (20) y `SUPPORT_EMAIL_DAILY_LIMIT` (3). Las claves de los contadores son HMAC y no contienen la IP o el correo en claro. Configurar correctamente el proxy antes de usar direcciones de cliente detrás de él.

Crear una cuenta EmailJS, conectar el servicio Gmail desde Email Services y crear una plantilla en Email Templates. Configurar el remitente del servicio conectado, destinatario `{{to_email}}`, asunto `{{subject}}` y contenido `{{message}}`. Guardar el ID de servicio, ID de plantilla, clave pública y clave privada exclusivamente como `EMAILJS_SERVICE_ID`, `EMAILJS_TEMPLATE_ID`, `EMAILJS_PUBLIC_KEY` y `EMAILJS_PRIVATE_KEY` en el entorno. Habilitar la autenticación privada del proveedor según su configuración.

## Operación

El worker consulta la cola cada 30 segundos, procesa hasta 20 eventos secuencialmente y coordina una petición por segundo entre instancias. Los límites del proveedor siguen aplicándose. Los errores 429 se reintentan tras 1, 5, 15 y 60 minutos, respetando Retry-After hasta `SUPPORT_MAX_RETRY_AFTER_SECONDS` (86400). Cinco intentos en total. Un resultado ambiguo o un lease vencido pasa a FAILED para revisión manual porque el proveedor no garantiza idempotencia. Verificar el historial del proveedor antes de cualquier reenvío manual.

Sin credenciales, los eventos quedan PENDING. Consultar `GET /api/v1/admin/support-operations` para ver configuración y cola con autorización de plataforma. Los health públicos conservan su respuesta mínima. Las alertas registran solo contadores o identificadores operativos.

Las solicitudes abiertas se conservan hasta su cierre. Las cerradas se purgan a los 90 días; los correos enviados o fallidos, a los 30 días. Los pendientes permanecen activos. La purga diaria elimina los registros y sus payloads.

## Comprobación externa

Con PostgreSQL, Turnstile y EmailJS configurados, crear una solicitud de prueba, cerrarla con un usuario autorizado y comprobar la aceptación del proveedor y la recepción en el buzón. Revisar el estado de la cola y probar fallos de configuración y reintentos. La aceptación HTTP del proveedor no garantiza la entrega al buzón.
