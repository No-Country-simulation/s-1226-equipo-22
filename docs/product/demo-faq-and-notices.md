# FAQ y aviso de prototipo para la demo (Squad Producto — issue #9)

Contenido mínimo de Producto para explicar el prototipo y completar el guion de la demo de EcoShop en el único país habilitado (**México, `MX`**, moneda **`MXN`**), alineado con `ARCHITECTURE.md` v1.6 y el conjunto ambiental versionado **`2026.1`** (issue #5).

## 1. Alcance y exclusiones

### Incluido en esta entrega
- **9 preguntas frecuentes (FAQ)** que cubren los cuatro bloques del guion acordado: catálogo, metodología e impacto estimado, compra de prueba y canal de contacto / asistente.
- **Aviso breve de prototipo** para México (`MX`), con variantes listas para banner/encabezado, pie de página y widget del asistente.
- **Trazabilidad de fuentes y límites** vinculada al set `2026.1` ([environmental-factors-2026.1.md](environmental-factors-2026.1.md), [factor-sources.md](factor-sources.md), [missing-data.md](missing-data.md)).
- Artefactos reproducibles para **Backend y Frontend** en `test-data/`:
  - `test-data/demo-faq-and-notices.json` (fuente canónica estructurada)
  - `test-data/load-demo-faq.sql` (carga idempotente en `faq_entries` de PostgreSQL)
  - `test-data/validate-demo-faq.py` (validador automático de correspondencia y reglas)

### Fuera de alcance de la demo (respetado)
- Políticas legales, fiscales, de devoluciones o de derechos del consumidor por país.
- Afirmaciones ambientales sin fuente verificada o relleno artificial a 20 FAQ.
- Artículos editoriales, avisos o localizaciones para países adicionales.

---

## 2. Aviso breve de prototipo (`MX` / `MXN`)

Textos aprobados por Producto para consumo directo de Frontend (issue #23).

### 2.1 Aviso breve (banner superior o cabecera)
> **Prototipo de demostración (México — MXN):** EcoShop es un prototipo funcional y no opera como tienda comercial. Las compras usan credenciales de prueba y las cifras de impacto ambiental son estimaciones basadas en el set 2026.1, no mediciones exactas ni certificaciones.

### 2.2 Aviso extendido (pie de página o sección informativa)
> EcoShop es un prototipo funcional de demostración habilitado únicamente para **México (`MX`)** con precios expresados en **MXN**. El flujo de compra utiliza un entorno de pruebas de Mercado Pago y datos de catálogo sintéticos; no representa una operación comercial real. Todas las cifras de huella ambiental (`kg CO2e`) son **estimaciones del MVP** calculadas con factores públicos versionados (`2026.1`, DEFRA/DESNZ 2026 bajo Open Government Licence v3.0) y comparadas frente a un **producto de referencia de la categoría**, no frente a un promedio de mercado. Consulta la metodología y sus límites en la documentación del proyecto.

### 2.3 Aviso del widget de chat (privacidad)
> Asistente de demostración: responde solo con información pública de EcoShop. No compartas datos personales, direcciones ni datos de pago. No se conserva una transcripción como historial; Backend puede conservar el mensaje ya redactado y datos técnicos para métricas operativas hasta 30 días.

---

## 3. Preguntas frecuentes (FAQ) del guion de demo

Todas las entradas se publican con `country_scope = 'MX'` y `published = true` en la tabla `faq_entries` (`V1__baseline_schema.sql`). Los identificadores son UUIDv7 deterministas del bloque `01a27c26-1400-7ccc-8000-000000000001`–`0009` (sin colisión con los bloques del issue #5 ni del issue #10).

### Bloque A — Catálogo

#### 1. `01a27c26-1400-7ccc-8000-000000000001`
- **Pregunta:** ¿Qué es EcoShop y qué incluye este catálogo de demostración?
- **Respuesta:** EcoShop es un prototipo de tienda en línea multimarca de productos sostenibles habilitado únicamente para México (MX), con precios expresados en MXN. El catálogo de esta demo utiliza una marca y productos sintéticos repartidos en cinco categorías (botellas y termos, bolsas reutilizables, textiles del hogar, cuidado personal y cocina sostenible) para mostrar cómo se presentan los productos y su impacto ambiental estimado. No opera como una tienda comercial real.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §0.3 y §17.1; `docs/product/environmental-factors-2026.1.md` §1.1 y §9.
- **IDs de fuente:** `architecture_v1_6`, `product_factors_2026_1`.

#### 2. `01a27c26-1400-7ccc-8000-000000000002`
- **Pregunta:** ¿Cómo se eligen las alternativas de menor huella que aparecen en un producto?
- **Respuesta:** El sistema muestra hasta tres alternativas activas de la misma categoría que tengan stock disponible en México y una huella ambiental estimada menor que la del producto que estás viendo. Se ordenan primero por menor huella estimada y, en caso de empate, por precio. Se calculan mediante reglas directas sobre el catálogo, sin aprendizaje automático, y siempre como valores estimados.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §9.8.
- **IDs de fuente:** `architecture_v1_6`.

---

### Bloque B — Metodología e impacto estimado

#### 3. `01a27c26-1400-7ccc-8000-000000000003`
- **Pregunta:** ¿Cómo se calcula la huella ambiental estimada de un producto?
- **Respuesta:** La huella se expresa en kg CO2e por unidad y suma tres componentes: los materiales del producto, su embalaje y el transporte estimado hasta México. El cálculo lo realiza únicamente el Backend con factores de emisión públicos del conjunto versionado 2026.1, redondeando el resultado interno a tres decimales y mostrando dos decimales en pantalla. Si un producto no tiene datos completos o su material no cuenta con factor verificado, no se inventa una cifra.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §9.2; `docs/product/environmental-factors-2026.1.md` §1 y §7; `docs/product/calculation-examples.md`.
- **IDs de fuente:** `architecture_v1_6`, `product_factors_2026_1`, `product_calculation_examples_2026_1`.

#### 4. `01a27c26-1400-7ccc-8000-000000000004`
- **Pregunta:** ¿Qué fuentes respaldan los datos ambientales y qué límites tienen estas estimaciones?
- **Respuesta:** Los factores de materiales, embalaje y transporte del conjunto 2026.1 provienen de la publicación oficial UK Government GHG Conversion Factors for Company Reporting 2026 de DEFRA/DESNZ (Reino Unido, licencia Open Government Licence v3.0). Estas cifras son estimaciones del prototipo y no sustituyen un análisis de ciclo de vida certificado. Sus límites principales son: la distancia doméstica en México usa un valor sintético de referencia de 1000 km por carretera (no calcula rutas reales por código postal), la categoría de textiles del hogar utiliza PET reciclado como aproximación y no representa fibras naturales, y materiales sin factor abierto verificable (como acero inoxidable o aluminio) no forman parte de este conjunto.
- **Respaldo:** DEFRA/DESNZ GHG Conversion Factors 2026 (OGL v3.0); `docs/product/environmental-factors-2026.1.md` §7–§10; `docs/product/factor-sources.md`; `docs/product/missing-data.md`.
- **IDs de fuente:** `defra_2026_collection`, `defra_2026_freight`, `product_factors_2026_1`, `product_missing_data_2026_1`, `product_factor_sources_2026_1`.

#### 5. `01a27c26-1400-7ccc-8000-000000000005`
- **Pregunta:** ¿Qué significan la calidad del dato, el nivel de impacto y el ahorro estimado?
- **Respuesta:** Cada huella se muestra acompañada de su calidad: ESTIMATED cuando la calcula la plataforma con el conjunto 2026.1, DECLARED si la aporta la marca sin verificación externa, o VERIFIED si cuenta con un informe LCA verificado. Para asignar el nivel de impacto (LOW_IMPACT, MEDIUM_IMPACT o HIGH_IMPACT) se compara la huella del producto contra un producto de referencia de la misma categoría (no un promedio de mercado). Por eso, cuando se muestra un ahorro, siempre se indica que es estimado frente a un producto de referencia de la categoría, y la comparación solo aplica entre productos funcionalmente comparables. Si la categoría no tiene referencia, el producto queda como UNRATED y no se muestra ahorro; los productos HIGH_IMPACT se muestran con la misma transparencia.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §9.3, §9.4 y §9.6; `docs/product/environmental-factors-2026.1.md` §9 y §9.1.
- **IDs de fuente:** `architecture_v1_6`, `product_factors_2026_1`.

#### 6. `01a27c26-1400-7ccc-8000-000000000006`
- **Pregunta:** ¿Cuándo se muestran sellos ambientales y qué significa el nivel NEUTRAL?
- **Respuesta:** Los sellos o certificaciones solo se muestran si fueron verificados (estado VERIFIED) y siguen vigentes; en la demo no se exhibe ninguna certificación sin respaldo. El nivel NEUTRAL solo se asigna cuando existe una certificación de carbono neutral verificada y vigente, se describe como compensado según certificación verificada y siempre se muestra junto con la huella bruta del producto, porque ningún producto se presenta como exento de emisiones.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §9.4 y §9.6 (reglas 3 y 4).
- **IDs de fuente:** `architecture_v1_6`.

---

### Bloque C — Compra de prueba

#### 7. `01a27c26-1400-7ccc-8000-000000000007`
- **Pregunta:** ¿Cómo funciona la compra de prueba en esta demo?
- **Respuesta:** Puedes armar el carrito sin iniciar sesión, pero para pasar al checkout debes iniciar sesión con una cuenta de prueba. El pago se realiza mediante Mercado Pago (Checkout Pro) en modo de pruebas para México (MXN): EcoShop redirige a Mercado Pago, nunca recibe datos de tarjeta y confirma el estado del pago directamente contra Mercado Pago. Al ser un prototipo de demostración, no se realizan cobros comerciales reales ni envíos físicos.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §1.1.B, §10.1, §10.2 y §13.1.
- **IDs de fuente:** `architecture_v1_6`.

#### 8. `01a27c26-1400-7ccc-8000-000000000008`
- **Pregunta:** ¿Qué ocurre con el stock y los precios durante el checkout de prueba?
- **Respuesta:** Antes de crear el pedido, el Backend cotiza y revalida cada SKU, el precio vigente en MXN, la tarifa de envío, la dirección y el stock disponible. Al confirmar el checkout, el stock se reserva de forma temporal durante 30 minutos mientras el pedido permanece pendiente de pago, y el impacto ambiental estimado queda guardado como instantánea del pedido. Si el precio cambió respecto al carrito, el sistema avisa para revisar el nuevo total antes de pagar.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §4.1, §6.2, §9.7 y §11.2–§11.3.
- **IDs de fuente:** `architecture_v1_6`.

---

### Bloque D — Canal de contacto y asistente

#### 9. `01a27c26-1400-7ccc-8000-000000000009`
- **Pregunta:** ¿Cómo funciona el asistente de EcoShop y cómo puedo contactar a una persona?
- **Respuesta:** El asistente responde preguntas en español usando únicamente el contexto público de EcoShop (preguntas frecuentes, datos de impacto del producto y alternativas). No inventa cifras, no accede a tu cuenta ni a tus pedidos y no realiza acciones sobre compras. Por tratarse de un prototipo, no compartas datos personales, direcciones ni datos de pago en el chat. La conversación no se conserva como historial. Backend puede conservar temporalmente el mensaje ya redactado y datos técnicos para métricas operativas; se purgan a los 30 días. Si el asistente no encuentra información suficiente o no está disponible, te mostrará la opción Hablar con una persona y el canal externo de contacto configurado para esta demo: ecoshop.marketplace@gmail.com. El enlace abre tu cliente de correo; EcoShop no envía ni confirma solicitudes.
- **Respaldo:** `ARCHITECTURE.md` v1.6 §4.2, §5.2, §6.3 y §12.2.
- **IDs de fuente:** `architecture_v1_6`.

---

## 4. Fuentes oficiales y enlaces de respaldo

| ID | Referencia | URL / Ruta | Licencia / Tipo |
| --- | --- | --- | --- |
| `defra_2026_collection` | DEFRA/DESNZ UK Government GHG Conversion Factors for Company Reporting 2026 (Material use) | https://www.gov.uk/government/collections/government-conversion-factors-for-company-reporting | Open Government Licence v3.0 (OGL v3.0) |
| `defra_2026_freight` | DEFRA/DESNZ UK Government GHG Conversion Factors for Company Reporting 2026 (Freighting goods) | https://www.gov.uk/government/publications/greenhouse-gas-reporting-conversion-factors-2026 | Open Government Licence v3.0 (OGL v3.0) |
| `product_factors_2026_1` | EcoShop Factores ambientales 2026.1 (issue #5) | `docs/product/environmental-factors-2026.1.md` | Internal project documentation |
| `product_missing_data_2026_1` | EcoShop Datos faltantes y límites conocidos 2026.1 (issue #5) | `docs/product/missing-data.md` | Internal project documentation |
| `architecture_v1_6` | EcoShop Arquitectura Base y Contratos de Integración v1.6 | `ARCHITECTURE.md` | Internal project documentation |
| `product_factor_sources_2026_1` | EcoShop Trazabilidad de factores 2026.1 (issue #5) | `docs/product/factor-sources.md` | Internal project documentation |
| `product_calculation_examples_2026_1` | EcoShop Ejemplos de cálculo 2026.1 (issue #5) | `docs/product/calculation-examples.md` | Internal project documentation |

---

## 5. Revisión de Producto (checklist de aceptación)

- [x] **Guion completo:** cubre catálogo (#1–#2), metodología e impacto estimado (#3–#6), compra de prueba (#7–#8) y asistente / canal de contacto (#9).
- [x] **Fuentes y límites:** toda afirmación ambiental cita DEFRA/DESNZ 2026 (OGL v3.0) y explicita los límites del set `2026.1` (distancia sintética `1000 km`, proxy `PET_RECYCLED` en textiles, línea base como producto de referencia, materiales excluidos).
- [x] **Anti-greenwashing (`ARCHITECTURE.md` §9.6):** usa *"estimado frente a un producto de referencia de la categoría"* (nunca "promedio de la categoría"); evita "libre de CO2" / "cero emisiones"; aclara que `NEUTRAL` requiere certificación verificada y vigente junto con huella bruta.
- [x] **Aviso de prototipo:** identifica la experiencia como prototipo de demostración para `MX` / `MXN` y aclara que las cifras ambientales son estimaciones y los pagos son de prueba.
- [x] **Sin contenido fuera de alcance:** no incluye políticas legales, fiscales ni de devoluciones, no habilita ni describe países distintos de México (`MX`), y no inventa cifras ni certificaciones.

Para reproducir las comprobaciones desde la raíz del repositorio, ejecuta `python test-data/validate-demo-faq.py` y `python -m unittest discover -s test-data -p test_validate_demo_faq.py`.
