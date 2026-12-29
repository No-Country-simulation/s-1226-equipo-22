# Cotización previa · Issue #31

`POST /api/v1/checkout/quote` calcula importes a partir de precios, stock y tarifas
de la base de datos. La operación es de lectura y no crea pedidos, reservas ni pagos.
El contrato está integrado en `docs/api/openapi.yaml` (etiqueta `checkout`).

## Uso

Enviar `country` y `lines` con `sku_id` y `quantity`. Sin dirección, envío y total
quedan pendientes. Para enviar `shipping_address_id`, la sesión CUSTOMER debe ser
dueña de la dirección. La tarifa se aplica por marca y considera `free_over` sobre
el subtotal de esa marca. Configurar PostgreSQL, `ECOSHOP_DEMO_COUNTRY` y
`ECOSHOP_DEMO_CURRENCY` en el servidor.

El límite local es de 120 solicitudes por minuto e IP remota por instancia. En un
despliegue con proxy o varias instancias se debe acordar el límite compartido.
`CheckoutPricing` reúne los importes de línea, el formato monetario y el envío por
marca. El ticket #18 deberá reutilizar estas reglas al confirmar la compra y
revalidar precios, envío y stock dentro de su transacción.

## Validación del catálogo

Cada SKU debe estar activo, con producto `ACTIVE`, precio en la moneda de la demo y
tarifa de envío configurada, incluso cuando no se envía dirección. Un SKU sin precio
o sin tarifa no es cotizable y responde `INVALID_REQUEST` (400). Es una decisión
deliberada alineada con ARCHITECTURE §3.6 y §10.2: el flujo de compra solo se expone
con precios, tarifa y datos completos.

## Información ambiental incompleta

La huella total (`footprint_kg_co2e`) es `null` si algún SKU carece de huella o de
versión de factores. El ahorro frente a la línea base (`avoided_vs_baseline_kg_co2e`)
es `null` salvo que **todos** los SKU del carrito tengan huella y línea base; nunca se
presenta el ahorro parcial de parte del carrito como si fuera el total. La versión de
factores (`factor_set_version`) es `null` si el carrito mezcla más de una versión.

## Validación

Desde `backend/` con JDK 25, ejecutar `./mvnw test` en Linux o
`.\mvnw.cmd test` en PowerShell. Las pruebas de integración usan PostgreSQL mediante
Testcontainers y requieren Docker. Sin Docker esas pruebas se omiten.

El endpoint está integrado en el contrato principal `docs/api/openapi.yaml`. Las reglas
monetarias viven en `CheckoutPricing`; el issue #18 (checkout) todavía no está
implementado, por lo que el reuso efectivo se demostrará cuando ese endpoint exista.

### Comprobación manual con PostgreSQL y datos de demo

1. Enviar `POST /api/v1/checkout/quote` con `country`, una línea de un SKU activo
   y sin dirección. Comprobar HTTP 200, subtotal y envío/total nulos.
2. Repetir con una dirección propia y un JWT válido. Comprobar HTTP 200,
   tarifa por marca y total igual al subtotal más envío.
3. Probar cantidad 0, país distinto, SKU inactivo y cantidad superior al stock.
   Comprobar 400, 422, 400 y 409 respectivamente.
4. Probar dirección sin sesión, inexistente, ajena y de otro país. Comprobar
   401, 404, 403 y 422 respectivamente.
5. Comparar stock, reservas y pedidos antes y después de repetir la solicitud.
   Deben permanecer sin cambios. Registrar las evidencias al ejecutar la demo.

Estos pasos requieren una instancia integrada y no se han ejecutado como parte
de las pruebas unitarias locales.
