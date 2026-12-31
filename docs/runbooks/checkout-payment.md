# Pagos y webhooks seguros · Issues #18 y #19

`POST /api/v1/checkout` confirma una compra para una sesión CUSTOMER: valida el carrito
contra una cotización vigente, crea el pedido `PENDING_PAYMENT` con instantáneas, reserva
stock y crea la preferencia de pago en Mercado Pago. Los datos de tarjeta nunca tocan el
backend (Checkout Pro con redirección). El contrato está integrado en
`docs/api/openapi.yaml` (etiqueta `checkout`).

## Configuración

Variables en `backend/.env` (ver `backend/.env.example`):

- `MP_ACCESS_TOKEN`: credencial de **prueba** del proveedor. Si está vacía, el endpoint
  responde `503 SERVICE_UNAVAILABLE` y no crea pedidos ni reservas.
- `MP_WEBHOOK_SECRET`: secreto para verificar la firma de los webhooks (usado en #19).
- `MP_BASE_URL`: por defecto `https://api.mercadopago.com`.
- `MP_NOTIFICATION_URL`: opcional. Si está vacía, se omite de la preferencia.
- `MP_BACK_URL_BASE`: configura la URL pública del Frontend `.../checkout/result` para
  que Mercado Pago regrese a EcoShop con `?order=<id>`. Si queda vacía, la preferencia no
  incluye URL de retorno y el cliente no verá la pantalla de resultado al volver del pago.
- `MP_TIMEOUT_SECONDS`: tiempo máximo de cada llamada al proveedor (por defecto 10 s).

El país y la moneda provienen de `ECOSHOP_DEMO_COUNTRY` y `ECOSHOP_DEMO_CURRENCY`.

## Confirmación desde Mercado Pago

Mercado Pago envía `POST /api/v1/webhooks/mercadopago?country=<ECOSHOP_DEMO_COUNTRY>`.
El Backend valida `x-signature` y `x-request-id` con `MP_WEBHOOK_SECRET`, rechaza firmas
con timestamps a más de 300 segundos del reloj del servidor y toma el
identificador firmado del pago, lo consulta con el proveedor y solo entonces utiliza
`external_reference` para encontrar el pedido. El estado del cuerpo del webhook y el
retorno del navegador no confirman pagos.

La clave única de `provider_events` evita repetir efectos para la misma combinación de
proveedor, identificador, estado y fecha de actualización. El resultado se escribe al
terminar el manejo. Los resultados finales ignoran duplicados; `RETRYABLE_REFUND` permite
reintentar el mismo evento mientras su reembolso siga en `REQUESTED` por timeout, error o
respuesta no terminal. Un rechazo explícito queda `FAILED` y el evento se marca `PROCESSED`,
para evitar volver a enviar automáticamente un reembolso que el proveedor rechazó. Firmas
inválidas responden 401 sin consultar pagos ni cambiar pedidos o stock. Los pagos de pedidos
desconocidos se registran como `IGNORED_UNKNOWN_ORDER` y responden 200 para evitar reintentos
permanentes. Los errores al consultar al proveedor o persistir el resultado responden 500
para que Mercado Pago reintente.

Las transiciones del pedido y el inventario usan transacciones propias y bloquean el pedido.
No se mantiene una transacción de base de datos al llamar a Mercado Pago. Si un pago tardío
no puede recuperar stock, el intento de reserva se revierte; la solicitud, la respuesta del
proveedor y el resultado del evento se guardan en transacciones separadas. Cada reintento usa
la clave estable `late-payment-no-stock:<order_id>`.

`POST /api/v1/orders/{id}/sync` mantiene la reconciliación bajo demanda y pasa el pago
consultado al mismo `PaymentEventHandler` que usa el webhook. La reconciliación automática
programada sigue fuera del alcance de la demo.

## Idempotencia

La cabecera `Idempotency-Key` es obligatoria (cadena no vacía de hasta 255 caracteres).
Se registra por `user_id` y `key` con el hash del cuerpo canónico y un `expires_at` de 48
horas.

- Misma clave y mismo cuerpo: se devuelve la misma respuesta sin nuevos efectos. Si el
  pedido ya tiene pago, se devuelve el pedido; si la preferencia quedó a medias, se
  reintenta la creación.
- Misma clave y cuerpo distinto: `409 IDEMPOTENCY_KEY_REUSED`.
- Entre la primera transacción y la creación de la preferencia se guarda un marcador
  `{"order_id": "..."}`; permite retomar un intento interrumpido sin duplicar el pedido.

## Revalidación de importes

Antes de generar efectos, el backend vuelve a cotizar con las mismas reglas que
`POST /api/v1/checkout/quote` y compara SKU, cantidad, precio unitario y total por línea,
más el envío y el total. Si algo cambió responde `409 PRICE_CHANGED` con el desglose
vigente (por línea `sku_id`, `quantity`, `unit_price`, `line_total`, `available_quantity`
y una entrada final con `shipping` y `total`) y **no** crea pedido, reserva ni
preferencia. El cliente debe reconfirmar y reintentar con una `Idempotency-Key` nueva.

## Consistencia y compensación

La creación sigue ARCHITECTURE §18.3:

1. Transacción 1: marcador de idempotencia, pedido `PENDING_PAYMENT`, líneas con
   instantáneas y reserva de stock atómica. Un stock insuficiente responde
   `409 INSUFFICIENT_STOCK` con `details`.
2. Llamada al proveedor para crear la preferencia con `external_reference = order.id` y
   `X-Idempotency-Key = order.id` (clave estable para no duplicar).
3. Transacción 2: guardar el pago y la URL, y fijar la respuesta canónica.

Si el proveedor falla de forma definitiva, se compensa cancelando el pedido (`CANCELLED`)
y liberando el stock, y se responde `502 PAYMENT_PROVIDER_ERROR`. Ese pedido conserva la
clave original como registro de idempotencia; repetirla devuelve el mismo error sin crear
otro intento ni otra reserva. Para iniciar una compra nueva, el cliente debe corregir el
problema del proveedor y usar una `Idempotency-Key` nueva. Si el backend cae entre los pasos 1 y 3, la reserva vence a los 30 minutos
(`RESERVATION_TTL_MINUTES`) y se libera sola.

El pedido devuelto es el canónico (ARCHITECTURE §6.2). `payment.redirect_url` solo se
expone mientras el pedido está en `PENDING_PAYMENT`; `reservation_expires_at` es `null`
cuando no hay una reserva viva.

## Alertas operativas de pagos

Un pago aprobado cuyo importe no coincide con `orders.total` no cambia el pedido ni consume
stock. El Backend abre `PAYMENT_AMOUNT_MISMATCH` y conserva el detalle esperado/recibido.
Los reembolsos tardíos no confirmados abren `LATE_PAYMENT_REFUND`; el reembolso queda
`REQUESTED` o `FAILED` y el pago no pasa a `REFUNDED`.

Consultar las alertas abiertas directamente en PostgreSQL:

```sql
SELECT order_id, alert_type, details, updated_at
FROM payment_operational_alerts
WHERE status = 'OPEN'
ORDER BY updated_at;
```

Después de corregir el importe en el proveedor, o cuando Mercado Pago permita recuperar un
reembolso rechazado, iniciar una sincronización bajo demanda del pedido. El webhook duplicado
no reintenta un rechazo explícito. Los fallos transitorios sí se reintentan al recibir de
nuevo el evento. Todo intento reutiliza la misma clave
`late-payment-no-stock:<order_id>`. La alerta se resuelve cuando el Backend confirma el
reembolso; la discrepancia de importe se resuelve al recibir un pago aprobado que coincide
con el total guardado.

## Alcance

Fuera del alcance: compra como invitado, países simultáneos, administración de tarifas,
reembolsos iniciados por administración/parciales y reconciliación automática programada.
El webhook, la sincronización bajo demanda `/orders/{id}/sync` y el reembolso idempotente
por pago tardío sin stock cubren el flujo de confirmación de #19. El historial
`GET /orders` y el detalle `GET /orders/{id}` exponen solo pedidos propios con sus snapshots
y fulfillments existentes (#20); no permiten gestionar estados de entrega por marca. La
cancelación del pedido corresponde a #24.

## Validación

Desde `backend/` con JDK 25, ejecutar `.\mvnw.cmd test` en PowerShell o `./mvnw test` en
Linux. Las pruebas de integración usan PostgreSQL mediante Testcontainers y requieren
Docker; sin Docker esas pruebas se omiten.

### Comprobación manual con PostgreSQL y datos de demo

1. Sin `MP_ACCESS_TOKEN`, enviar un checkout válido y comprobar `503 SERVICE_UNAVAILABLE`
   sin pedido ni reserva.
2. Con credenciales de prueba, enviar un checkout con importes que coincidan con la
   cotización. Comprobar `201`, estado `PENDING_PAYMENT`, `payment.redirect_url` no nulo y
   stock reservado.
3. Repetir la misma `Idempotency-Key` y el mismo cuerpo: misma respuesta, sin pedido ni
   reserva nuevos.
4. Reutilizar la clave con un cuerpo distinto: `409 IDEMPOTENCY_KEY_REUSED`.
5. Enviar importes desactualizados: `409 PRICE_CHANGED` con el desglose vigente y sin
   efectos.
6. Solicitar más cantidad que el stock: `409 INSUFFICIENT_STOCK` con `details`.
7. Provocar un fallo del proveedor (token o `MP_BASE_URL` inválidos): `502`
   `PAYMENT_PROVIDER_ERROR` y el pedido queda `CANCELLED` con el stock liberado.
8. Entregar una notificación firmada con pago aprobado; validar consulta del pago y
   transición a `PAID`. Repetir exactamente el evento y verificar que no se repitan los
   efectos sobre pedido, stock ni entregas.
9. Enviar una firma inválida y verificar `401` sin cambios de pedido ni stock.
10. Enviar una referencia externa desconocida y verificar `200` con registro
    `IGNORED_UNKNOWN_ORDER`.

Estos pasos requieren una instancia integrada y un proveedor accesible; no se ejecutan
como parte de las pruebas unitarias locales.

## Validación integrada pendiente

Las pruebas del Frontend usan APIs simuladas. La validación integrada real con Mercado
Pago sigue pendiente y cubre: creación de la preferencia, URL de retorno configurada con
`MP_BACK_URL_BASE`, consulta del pedido después del retorno, confirmación del pago por el
Backend y el caso en que el proveedor no devuelve una URL de pago. Se comprueba solo con
las credenciales de prueba y una instancia integrada.
