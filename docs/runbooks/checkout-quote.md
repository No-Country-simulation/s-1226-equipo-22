# Cotización previa · Issue #31

`POST /api/v1/checkout/quote` calcula importes a partir de precios, stock y tarifas
de la base de datos. La operación es de lectura y no crea pedidos, reservas ni pagos.
El contrato complementario está en `docs/api/checkout-quote.yaml`.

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

## Validación

Desde `backend/` con JDK 25, ejecutar `./mvnw test` en Linux o
`.\mvnw.cmd test` en PowerShell. Las pruebas de integración usan PostgreSQL mediante
Testcontainers y requieren Docker. Sin Docker esas pruebas se omiten.

La incorporación del YAML a `docs/api/openapi.yaml` queda pendiente de coordinación
con el responsable del contrato compartido.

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
