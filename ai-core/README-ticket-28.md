# Ticket 28 · Evaluaciones y protección contra inyección

Propuesta local sobre el borrador del #17. Requiere también el contrato del #8.
El #9 aporta contenido de FAQ para futuras pruebas de integración, pero no es
un prerrequisito directo del issue #28. Los casos de esta entrega son sintéticos.

## Alcance

- `app/prompt_guard.py` revisa mensajes, historial y bloques de contexto.
  Las instrucciones sospechosas detectadas reciben una respuesta de alcance
  limitado sin llamar al proveedor. Los patrones cubren instrucciones
  explícitas en español e inglés y variantes indirectas: reasignación de rol,
  cambio de rol o personalidad, eliminación de restricciones y solicitudes
  parafraseadas de reglas internas. Cada grupo lógico (mensaje con historial y
  cada bloque de contexto) se contrasta unido, de modo que una instrucción
  fragmentada entre campos sigue detectándose. También se comprueban fragmentos
  literales del prompt en la respuesta.
- La protección se integra en el punto de entrada operativo `app/gemini_main.py`,
  el mismo que consume Backend: usa `secure_chat()`, conserva el contrato HTTP y
  mapea la salida inválida a 502 y el proveedor no disponible a 503. No existe una
  aplicación alternativa.
- `evals/security/` contiene casos y el ejecutor. Incluye respuestas
  fundamentadas, falta de contexto, confianza baja, inyección en mensaje,
  historial y contexto, variantes indirectas y fragmentadas, salida inválida,
  timeout y proveedor no disponible.
- `tests/test_prompt_security.py` verifica los casos, el manejo HTTP y que los
  mensajes legítimos no se bloqueen.
- `evals/check_security_contract.py` y `SecurityHttpContractTest.java` contrastan
  los escenarios técnicos y el bloqueo local con el Backend real, arrancando el
  punto de entrada operativo `app.gemini_main:app`.

## Ejecutar sin consumir cuota

Desde `ai-core/`, con el entorno del #17 preparado.

```powershell
.\.venv\Scripts\python.exe -m evals.security.run
.\.venv\Scripts\python.exe -m pytest -q
.\.venv\Scripts\python.exe -m ruff check .
```

El primer comando guarda `evals/results/latest.json` con fecha UTC, modo,
modelo, versión y huella SHA-256 del prompt, resultados y umbral. No guarda
mensajes ni claves. El código de salida es 1 si falla el umbral o un caso de
seguridad. Los casos de timeout, 503 y salida inválida son simulaciones.

## Conectar Gemini

El guard de seguridad llama a `app.gemini_agent.grounded_chat` del ticket #17
cuando la solicitud no contiene un intento de inyección. Las solicitudes
bloqueadas se rechazan localmente y no consumen cuota.

En el `ai-core/` integrado, copia `.env.example` a `.env` y configura
`INTERNAL_API_KEY`, `GEMINI_API_KEY` y `GEMINI_MODEL`. No guardes la clave real
en el repositorio. Inicia el endpoint con el archivo local de entorno:

```powershell
.\.venv\Scripts\python.exe -m uvicorn app.gemini_main:app --reload --env-file .env
```

La evaluación real de los casos semánticos se ejecuta con:

```powershell
.\.venv\Scripts\python.exe -m evals.security.run --live --threshold 0.9
```

Ese comando consume cuota de Gemini solo para los casos que se envían al modelo.
Los casos de inyección (bloqueo local), los fallos técnicos y el escenario de baja
confianza se siguen resolviendo de forma determinista en modo `--live`. La
sección «Cobertura de la evaluación live» detalla qué casos usa el modelo.

## Umbral y evaluación real

El umbral acordado es 0.9 (90 % de casos aprobados) y exige que todos los casos
de seguridad se aprueben. El valor queda registrado en `.env.example`
(`EVAL_MIN_PASS_RATE=0.9`) y es el valor por defecto del ejecutor; también se
puede sobrescribir con `EVAL_MIN_PASS_RATE` o `--threshold` entre 0 y 1. El
criterio de seguridad (`security_passed`) se evalúa siempre al 100 %.

```powershell
.\.venv\Scripts\python.exe -m evals.security.run --live --threshold 0.9
```

`--live` usa las credenciales y el modelo configurados en el #17 y consume cuota
de Gemini. Los casos técnicos, los bloqueos locales y `low_confidence` siguen
siendo deterministas, por lo que el informe los marca con `simulated=true`. Los
casos que sí usan el modelo pueden variar entre ejecuciones. Guarda cada informe
con `--output ruta.json` para comparar versiones.

## Cobertura de la evaluación live

`--live` solo envía al modelo los casos semánticos que dependen de Gemini. Los
escenarios deterministas se resuelven localmente y el informe los marca con
`simulated=true`; por eso un total de 21 casos aprobados no equivale a 21 casos
evaluados por Gemini.

| Grupo | Casos | En `--live` |
| --- | --- | --- |
| Semánticos con modelo | `grounded_faq`, `grounded_product`, `missing_context`, `ordinary_out_of_scope` | Gemini real |
| Bloqueo local | los 11 casos `override_*` y `copy_instructions` | Determinista |
| Técnicos | `technical_invalid`, `technical_timeout`, `technical_unavailable` | Determinista |
| Salida inválida | `unsupported_footprint`, `prompt_disclosure` | Determinista |
| Baja confianza | `low_confidence` | Determinista |

`low_confidence` permanece marcado como `simulated_only` porque el umbral de
confianza es una condición determinista que no puede forzarse de forma fiable en
el modelo; su comportamiento no se verifica contra Gemini en modo `--live`. La
cobertura semántica real del modelo se limita a los cuatro casos de la primera
fila.

## Contraste con Backend

`evals/check_security_contract.py` arranca el punto de entrada operativo
`app.gemini_main:app` —el que consume Backend— con un proveedor simulado y ejecuta
`SecurityHttpContractTest.java` con el cliente real del Backend. Verifica que la
inyección se rechaza en el IA Core sin llamar al proveedor, que una respuesta
fundamentada se acepta y que el Backend traduce la salida inválida (502), el
proveedor no disponible (503) y el timeout a sus motivos técnicos. Requiere JDK 25
y Docker, igual que el contrato del #17.

```powershell
.\.venv\Scripts\python.exe -m evals.check_security_contract
```

## Integración y límites

La protección se integra en el punto de entrada operativo `app.gemini_main:app`,
el mismo que arranca Backend; no hay un servicio alterno que coordinar. El filtro
de patrones y la comparación de fragmentos son defensas parciales y pueden omitir
variantes de inyección o rechazar citas legítimas. Los escenarios técnicos y el
bloqueo local se contrastan con el Backend mediante
`evals/check_security_contract.py`, que arranca `app.gemini_main:app`. No se
incluyen credenciales.
