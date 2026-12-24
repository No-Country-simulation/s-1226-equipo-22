# Ticket 28 · Evaluaciones y protección contra inyección

Propuesta local sobre el borrador del #17. Requiere también el contrato del #8.
El #9 aporta contenido de FAQ para futuras pruebas de integración, pero no es
un prerrequisito directo del issue #28. Los casos de esta entrega son sintéticos.

## Alcance

- `app/prompt_guard.py` revisa mensajes, historial y bloques de contexto.
  Las instrucciones sospechosas detectadas reciben una respuesta de alcance
  limitado sin llamar al proveedor. También se comprueban fragmentos literales
  del prompt en la respuesta.
- `app/secure_main.py` ofrece un punto de entrada que conserva el contrato HTTP.
- `evals/security/` contiene casos y el ejecutor. Incluye respuestas
  fundamentadas, falta de contexto, confianza baja, inyección en mensaje,
  historial y contexto, salida inválida, timeout y proveedor no disponible.
- `tests/test_prompt_security.py` verifica los casos y el manejo HTTP.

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
.\.venv\Scripts\python.exe -m uvicorn app.secure_main:app --reload --env-file .env
```

La evaluación real de los casos semánticos se ejecuta con:

```powershell
.\.venv\Scripts\python.exe -m evals.security.run --live --threshold 1.0
```

Ese comando consume cuota de Gemini. Los casos de inyección y los fallos
técnicos siguen siendo deterministas o simulados en modo `--live`.

## Umbral y evaluación real

La propuesta inicial exige 100 % de casos aprobados y todos los casos de
seguridad aprobados. El líder debe acordar el umbral antes de aceptar el ticket.
Se puede configurar con `EVAL_MIN_PASS_RATE` o `--threshold` entre 0 y 1.

```powershell
.\.venv\Scripts\python.exe -m evals.security.run --live --threshold 1.0
```

`--live` usa las credenciales y el modelo configurados en el #17 y consume cuota
de Gemini. Los casos técnicos y los bloqueos locales siguen siendo simulados o
deterministas. Los casos semánticos pueden variar entre ejecuciones. Guarda cada
informe con `--output ruta.json` para comparar versiones.

## Integración y límites

El punto de entrada propuesto es `app.secure_main:app`. Para incorporarlo se
necesita el #17, su prompt y sus dependencias. Coordinar el cambio del arranque
con el responsable antes de integrar. El filtro de patrones y la comparación
de fragmentos son defensas parciales y pueden omitir variantes de inyección o
rechazar citas legítimas. Los casos reales y el flujo técnico de Backend
requieren validación conjunta. No se incluyen credenciales.
