# Ticket 17 · Respuestas fundamentadas en español

Propuesta local para integrar Gemini al contrato del ticket 8. Los archivos del
contrato original se conservan. El nuevo punto de entrada es `app.gemini_main:app`.
Los contratos de #8 y #16 están integrados en `develop`. La PR #54 incorporó la puerta Backend.

## Preparación

Desde PowerShell, dentro de `ai-core/`, con Python 3.12:

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-gemini.txt
.\.venv\Scripts\python.exe -m pip install -r requirements-dev.txt
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

En el archivo local `.env` configura `INTERNAL_API_KEY`, `GEMINI_API_KEY` y
`GEMINI_MODEL` con un modelo Flash habilitado para el proyecto. Mantén
`DEMO_COUNTRY=MX` y configura `AGENT_CONFIDENCE_THRESHOLD` si corresponde.
No publiques claves ni el archivo `.env`. No se necesita una clave Gemini para
ejecutar las pruebas con proveedor simulado.

## Ejecución

```powershell
.\.venv\Scripts\python.exe -m uvicorn app.gemini_main:app --reload
```

El contrato HTTP se mantiene en `POST /api/v1/ai/chat` con `X-Internal-Key`.
El proveedor recibe únicamente el mensaje, historial y contexto normalizados
por Backend. El servicio no busca datos ni decide el estado del chat.
El límite de espera de la aplicación es de 7 segundos y no hay reintentos propios.
El SDK de Gemini recibe un plazo HTTP de 10 segundos, su mínimo admitido.
Una salida inválida devuelve 502 y un proveedor no disponible devuelve 503.

## Validación local

```powershell
.\.venv\Scripts\python.exe -m ruff check .
.\.venv\Scripts\python.exe -m pytest -q
```

Las pruebas usan datos sintéticos y un proveedor simulado. La comprobación real
con Gemini requiere credenciales del equipo y una solicitud autorizada.
El prompt versionado está en `prompts/agent.v1.md`.

El validador contrasta los números de la respuesta con los bloques citados y
comprueba las cifras de huella contra unidades o campos `*_kg_co2e`. Rechaza
cantidades ambientales escritas con palabras. Las pruebas de regresión están en
`tests/test_footprint_regression.py`. Para bloques de producto, cada cifra de
huella requiere el nombre del título del bloque en la misma oración, incluso
cuando solo se cita un producto. Las comparaciones ambiguas
con varios productos en una oración se rechazan. La comprobación cubre cifras
con unidad o expresiones simples de huella y nombres presentes en los bloques.
Una huella de producto sin nombre explícito se rechaza. Los nombres
desconocidos, las referencias indirectas y las afirmaciones no
numéricas requieren una validación semántica adicional.

La salida se valida como texto plano y se rechazan etiquetas HTML y formatos
Markdown habituales. También se comprueba la coherencia entre intención,
contexto y motivos.

Para textos breves, los nombres que coinciden exactamente con el título de un
bloque citado y un conjunto pequeño de términos españoles conocidos se aceptan
sin clasificación estadística. El resto se somete al detector de español con
umbral de 0,75. Las respuestas ambiguas pueden rechazarse y los títulos citados
pueden contener nombres en otros idiomas.

## Validación semántica pendiente

Las referencias y cifras válidas no demuestran que cada afirmación esté
respaldada ni que una cifra corresponda al producto mencionado. Para una fase
posterior se propone preparar ejemplos etiquetados con afirmaciones, bloque y
producto correctos, incluidos casos con cifras intercambiadas. Con ellos se
puede evaluar un verificador de correspondencia por afirmación. El equipo debe
acordar los umbrales de aceptación y el tratamiento de casos inciertos antes de
activar ese verificador. La fundamentación completa sigue sin estar garantizada.

## Evidencia funcional

El workflow ejecuta las pruebas funcionales de Gemini, formato, huella,
atribución de productos y expectativas del evaluador. La ejecución local de
esta revisión aprobó 30 casos de Gemini y 48 casos adicionales. Las pruebas
usan respuestas simuladas. La aceptación formal del criterio de español,
texto plano y cifras en #17 permanece pendiente de revisión del equipo.

El evaluador compara motivos y referencias exactos, confianza global y mensajes
de falta de contexto o fuera de alcance. Estas comprobaciones no miden toda la
calidad semántica del modelo. La evaluación externa con `--live` requiere
autorización y todavía no se ha ejecutado en esta revisión.

Para falta de contexto y fuera de alcance se exige el mensaje fijo indicado
en el prompt. Una respuesta distinta produce 502, incluso si incluye el motivo
correcto. Esta restricción permite verificar explícitamente ambos escenarios.
Para una solicitud de atención humana, IA Core devuelve `HUMAN_HANDOFF` y el
acuse «Has solicitado atención humana.» sin requerir contexto. Backend decide
`NEEDS_HUMAN` y deriva `handoff.offered = true` incluso con motivos vacíos.

La integración HTTP con Backend (#16) se verifica con el comando de contrato indicado abajo. Las pruebas locales con proveedor simulado no verifican el servicio externo de Gemini.

## Evaluaciones con Gemini

Las pruebas de `pytest` usan un proveedor simulado y no generan consumo.
Para evaluar los cuatro casos sintéticos con Gemini, con las credenciales
del equipo y autorización para usar su cuota, ejecuta desde `ai-core/`.

```powershell
.\.venv\Scripts\python.exe -m evals.run --live
```

El servicio reutiliza el contrato de #8 y la puerta Backend de #16. Para iniciar el servicio
con Gemini, instala `requirements-gemini.txt` y ejecuta `app.gemini_main:app`.

## Contrato HTTP con Backend

Con JDK 25, Docker y las dependencias de Python instaladas, ejecuta desde
`ai-core/`:

```powershell
.\.venv\Scripts\python.exe -m evals.check_backend_contract
```

El comando levanta `app.gemini_main:app` con un proveedor simulado y ejecuta
el cliente Java contra HTTP real. Comprueba una respuesta fundamentada,
salida inválida, proveedor no disponible y timeout. Requiere PostgreSQL mediante
Testcontainers. La prueba de contrato se omite en la suite normal si no se
define `GEMINI_CONTRACT_URL`. No consume cuota de Gemini.

El workflow `Contrato Gemini y Backend` ejecuta el comando en cada PR y en
los cambios a `develop`. El comando exige un informe con las cinco pruebas
ejecutadas sin omisiones ni errores.
