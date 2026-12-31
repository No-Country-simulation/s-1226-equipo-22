-- Carga idempotente de las FAQ de demostración para México (issue #9).
-- Ejecutar después de V1__baseline_schema.sql.
-- Fuente canónica: test-data/demo-faq-and-notices.json y docs/product/demo-faq-and-notices.md.

BEGIN;

INSERT INTO faq_entries (id, question, answer, country_scope, published)
VALUES
  (
    '01a27c26-1400-7ccc-8000-000000000001'::uuid,
    '¿Qué es EcoShop y qué incluye este catálogo de demostración?',
    'EcoShop es un prototipo de tienda en línea multimarca de productos sostenibles habilitado únicamente para México (MX), con precios expresados en MXN. El catálogo de esta demo utiliza una marca y productos sintéticos repartidos en cinco categorías (botellas y termos, bolsas reutilizables, textiles del hogar, cuidado personal y cocina sostenible) para mostrar cómo se presentan los productos y su impacto ambiental estimado. No opera como una tienda comercial real.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000002'::uuid,
    '¿Cómo se eligen las alternativas de menor huella que aparecen en un producto?',
    'El sistema muestra hasta tres alternativas activas de la misma categoría que tengan stock disponible en México y una huella ambiental estimada menor que la del producto que estás viendo. Se ordenan primero por menor huella estimada y, en caso de empate, por precio. Se calculan mediante reglas directas sobre el catálogo, sin aprendizaje automático, y siempre como valores estimados.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000003'::uuid,
    '¿Cómo se calcula la huella ambiental estimada de un producto?',
    'La huella se expresa en kg CO2e por unidad y suma tres componentes: los materiales del producto, su embalaje y el transporte estimado hasta México. El cálculo lo realiza únicamente el Backend con factores de emisión públicos del conjunto versionado 2026.1, redondeando el resultado interno a tres decimales y mostrando dos decimales en pantalla. Si un producto no tiene datos completos o su material no cuenta con factor verificado, no se inventa una cifra.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000004'::uuid,
    '¿Qué fuentes respaldan los datos ambientales y qué límites tienen estas estimaciones?',
    'Los factores de materiales, embalaje y transporte del conjunto 2026.1 provienen de la publicación oficial UK Government GHG Conversion Factors for Company Reporting 2026 de DEFRA/DESNZ (Reino Unido, licencia Open Government Licence v3.0). Estas cifras son estimaciones del prototipo y no sustituyen un análisis de ciclo de vida certificado. Sus límites principales son: la distancia doméstica en México usa un valor sintético de referencia de 1000 km por carretera (no calcula rutas reales por código postal), la categoría de textiles del hogar utiliza PET reciclado como aproximación y no representa fibras naturales, y materiales sin factor abierto verificable (como acero inoxidable o aluminio) no forman parte de este conjunto.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000005'::uuid,
    '¿Qué significan la calidad del dato, el nivel de impacto y el ahorro estimado?',
    'Cada huella se muestra acompañada de su calidad: ESTIMATED cuando la calcula la plataforma con el conjunto 2026.1, DECLARED si la aporta la marca sin verificación externa, o VERIFIED si cuenta con un informe LCA verificado. Para asignar el nivel de impacto (LOW_IMPACT, MEDIUM_IMPACT o HIGH_IMPACT) se compara la huella del producto contra un producto de referencia de la misma categoría (no un promedio de mercado). Por eso, cuando se muestra un ahorro, siempre se indica que es estimado frente a un producto de referencia de la categoría, y la comparación solo aplica entre productos funcionalmente comparables. Si la categoría no tiene referencia, el producto queda como UNRATED y no se muestra ahorro; los productos HIGH_IMPACT se muestran con la misma transparencia.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000006'::uuid,
    '¿Cuándo se muestran sellos ambientales y qué significa el nivel NEUTRAL?',
    'Los sellos o certificaciones solo se muestran si fueron verificados (estado VERIFIED) y siguen vigentes; en la demo no se exhibe ninguna certificación sin respaldo. El nivel NEUTRAL solo se asigna cuando existe una certificación de carbono neutral verificada y vigente, se describe como compensado según certificación verificada y siempre se muestra junto con la huella bruta del producto, porque ningún producto se presenta como exento de emisiones.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000007'::uuid,
    '¿Cómo funciona la compra de prueba en esta demo?',
    'Puedes armar el carrito sin iniciar sesión, pero para pasar al checkout debes iniciar sesión con una cuenta de prueba. El pago se realiza mediante Mercado Pago (Checkout Pro) en modo de pruebas para México (MXN): EcoShop redirige a Mercado Pago, nunca recibe datos de tarjeta y confirma el estado del pago directamente contra Mercado Pago. Al ser un prototipo de demostración, no se realizan cobros comerciales reales ni envíos físicos.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000008'::uuid,
    '¿Qué ocurre con el stock y los precios durante el checkout de prueba?',
    'Antes de crear el pedido, el Backend cotiza y revalida cada SKU, el precio vigente en MXN, la tarifa de envío, la dirección y el stock disponible. Al confirmar el checkout, el stock se reserva de forma temporal durante 30 minutos mientras el pedido permanece pendiente de pago, y el impacto ambiental estimado queda guardado como instantánea del pedido. Si el precio cambió respecto al carrito, el sistema avisa para revisar el nuevo total antes de pagar.',
    'MX',
    true
  ),
  (
    '01a27c26-1400-7ccc-8000-000000000009'::uuid,
    '¿Cómo funciona el asistente de EcoShop y cómo puedo contactar a una persona?',
    'El asistente responde preguntas en español usando únicamente el contexto público de EcoShop (preguntas frecuentes, datos de impacto del producto y alternativas). No inventa cifras, no accede a tu cuenta ni a tus pedidos y no realiza acciones sobre compras. Por tratarse de un prototipo, no compartas datos personales, direcciones ni datos de pago en el chat. La conversación no se conserva como historial. Backend puede conservar temporalmente el mensaje ya redactado y datos técnicos para métricas operativas; se purgan a los 30 días. Si el asistente no encuentra información suficiente o no está disponible, te mostrará la opción Hablar con una persona y el canal externo de contacto configurado para esta demo: ecoshop.marketplace@gmail.com. El enlace abre tu cliente de correo; EcoShop no envía ni confirma solicitudes.',
    'MX',
    true
  )
ON CONFLICT (id) DO UPDATE SET
  question = EXCLUDED.question,
  answer = EXCLUDED.answer,
  country_scope = EXCLUDED.country_scope,
  published = EXCLUDED.published;

DO $$
DECLARE
  v_count integer;
  v_empty_vectors integer;
BEGIN
  SELECT count(*) INTO v_count
    FROM faq_entries
   WHERE id IN (
     '01a27c26-1400-7ccc-8000-000000000001'::uuid,
     '01a27c26-1400-7ccc-8000-000000000002'::uuid,
     '01a27c26-1400-7ccc-8000-000000000003'::uuid,
     '01a27c26-1400-7ccc-8000-000000000004'::uuid,
     '01a27c26-1400-7ccc-8000-000000000005'::uuid,
     '01a27c26-1400-7ccc-8000-000000000006'::uuid,
     '01a27c26-1400-7ccc-8000-000000000007'::uuid,
     '01a27c26-1400-7ccc-8000-000000000008'::uuid,
     '01a27c26-1400-7ccc-8000-000000000009'::uuid
   )
     AND country_scope = 'MX'
     AND published = true;

  IF v_count <> 9 THEN
    RAISE EXCEPTION 'Se esperaban 9 FAQ publicadas para MX, encontradas: %', v_count;
  END IF;

  SELECT count(*) INTO v_empty_vectors
    FROM faq_entries
   WHERE id IN (
     '01a27c26-1400-7ccc-8000-000000000001'::uuid,
     '01a27c26-1400-7ccc-8000-000000000002'::uuid,
     '01a27c26-1400-7ccc-8000-000000000003'::uuid,
     '01a27c26-1400-7ccc-8000-000000000004'::uuid,
     '01a27c26-1400-7ccc-8000-000000000005'::uuid,
     '01a27c26-1400-7ccc-8000-000000000006'::uuid,
     '01a27c26-1400-7ccc-8000-000000000007'::uuid,
     '01a27c26-1400-7ccc-8000-000000000008'::uuid,
     '01a27c26-1400-7ccc-8000-000000000009'::uuid
   )
     AND (search_vector IS NULL OR search_vector = ''::tsvector);

  IF v_empty_vectors <> 0 THEN
    RAISE EXCEPTION 'Existen % FAQ sin search_vector generado', v_empty_vectors;
  END IF;
END $$;

COMMIT;
