# Recorrido de aceptación

## Preparación

1. Producto confirma versión del despliegue, responsables y alcance. Registrar
   commit de Backend, Frontend e IA Core y fecha de la sesión.
2. Backend carga en un entorno aislado el esquema, el set ambiental 2026.1 y el
   catálogo de prueba conforme a sus instrucciones. Verificar los conteos, la
   tarifa de Agua Viva en MX y que el cálculo de impacto esté publicado.
3. Verificar con los responsables las credenciales de prueba de Auth0, Mercado
   Pago y Gemini, el país MX y la moneda MXN. Registrar solo la confirmación.
4. Preparar cuentas de prueba distintas para comprobar aislamiento. Mantener
   una copia del entorno de prueba para casos que cambian stock o precios.
5. Abrir la matriz y asignar una persona a cada caso. Definir dónde guardar
   capturas redactadas y quién decide ante bloqueos.

## Recorrido principal

1. Inicio y catálogo. Abrir landing, buscar una botella, filtrar y abrir la
   ficha. Confirmar precio y stock en vivo. Registrar D05 a D07.
2. Impacto. Revisar calidad, metodología, referencia y alternativas. La botella
   azul del ejemplo C usa 0.291 kg CO2e a tres decimales y 0.29 en pantalla.
   Su referencia es 0.513. Verificar que el resultado del servicio coincida
   antes de aprobar D08 y D09. Ver D10 a D12 con fixtures separados.
3. Identidad y carrito. Agregar BOT-750-AZ, cambiar cantidad y entrar con una
   cuenta CUSTOMER de prueba. El catálogo propuesto por #10 fija 349.00 MXN
   por unidad. Confirmar precio en vivo antes de cotizar. Registrar D13 y D14.
4. Cotización. Probar primero sin dirección y luego con dirección propia MX.
   Con dos unidades a 349.00 y tarifa 80.00, sin descuentos adicionales, el
   ejemplo esperado es 698.00 + 80.00 = 778.00 MXN. Recalcular si los datos
   efectivos cambian. Registrar D15 y D16.
5. Checkout. Confirmar importes vigentes y redirigir al entorno de pruebas de
   Mercado Pago. Verificar reserva e idempotencia. Registrar D19 a D24.
6. Pedido. Consultar el estado que informa Backend. El retorno del navegador
   por sí solo no confirma el pago. Probar sincronización según disponibilidad.
7. Agente. Preguntar por metodología y por una ficha con contexto público.
   Probar ausencia de contexto, inyección y fallo del proveedor de forma
   controlada. Verificar canal externo de contacto. Registrar D27 a D34.

## Casos negativos y controles

Ejecutar D17, D18, D20 a D26 y D33 a D35 en el entorno aislado y autorizado.
No modificar precios ni stock del entorno de presentación. Coordinar con
Backend las simulaciones de errores y eventos de pago. Si no existe el
entorno necesario, registrar BLOCKED con el issue y la decisión.

Revisar teclado, foco, contraste y axe en las páginas clave. Medir rendimiento
con las herramientas y condiciones de D36 a D44. Los resultados de una
muestra local no demuestran por sí solos percentiles de campo ni disponibilidad
mensual. Registrar ventana, carga, dispositivo y versión.

## Cierre

Producto revisa evidencias y defectos con cada responsable. En D45 registrar
la decisión de presentar, presentar un recorrido parcial identificado o posponer.
Un recorrido parcial no cumple la aceptación completa. No declarar la demo
aprobada mientras existan bloqueos del alcance sin resolver.