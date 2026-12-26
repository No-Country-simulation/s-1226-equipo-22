# Ticket 17 · Respuestas fundamentadas en español

Propuesta local para integrar Gemini al contrato del ticket 8. Los archivos del
contrato original se conservan. El nuevo punto de entrada es `app.gemini_main:app`.
Requiere el contrato de #8 y coordinar la integración con el responsable de #16.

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
`tests/test_footprint_regression.py`. La comprobación numérica no garantiza que
las afirmaciones no numéricas estén respaldadas ni que una cifra se atribuya
al producto correcto. El prompt exige usar solo los bloques recibidos, pero
no existe una validación semántica determinista de todas las afirmaciones.

La salida también se somete a detección estadística de español y a comprobaciones
de coherencia entre intención, contexto y motivos. Las respuestas ambiguas o
demasiado breves pueden rechazarse por el detector de idioma.
Para falta de contexto y fuera de alcance se exige el mensaje fijo indicado
en el prompt. Una respuesta distinta produce 502, incluso si incluye el motivo
correcto. Esta restricción permite verificar explícitamente ambos escenarios.

El cierre de #17 requiere verificar la integración con #16, que sigue siendo
un prerrequisito del ticket. Las pruebas locales con proveedor simulado cubren
el contrato de IA Core y permiten avanzar de forma independiente.
## Evaluaciones con Gemini

Las pruebas de `pytest` usan un proveedor simulado y no generan consumo.
Para evaluar los cuatro casos sintéticos con Gemini, con las credenciales
del equipo y autorización para usar su cuota, ejecuta desde `ai-core/`.

```powershell
.\.venv\Scripts\python.exe -m evals.run --live
```

El servicio reutiliza el contrato de #8. Coordina con Backend la integración
del punto de entrada y la puerta de acceso de #16. Para iniciar el servicio
con Gemini, instala `requirements-gemini.txt` y ejecuta `app.gemini_main:app`.
