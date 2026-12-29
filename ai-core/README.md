# EcoShop AI Core

Servicio independiente de IA Core con Python 3.12+, FastAPI y Pydantic v2. Implementa `POST /api/v1/ai/chat`, validación del contrato de entrada y salida, autenticación interna, respuestas de error estandarizadas y un mock determinista que no requiere credenciales de Gemini.

## Referencias vigentes

- [Issue #8: Servicio IA Core y contrato](https://github.com/No-Country-simulation/s-1226-equipo-22/issues/8)
- [ARCHITECTURE.md v1.6 en `develop`](https://github.com/No-Country-simulation/s-1226-equipo-22/blob/develop/ARCHITECTURE.md) (§§ 0.1, 0.2, 4.2, 5 y 8.2)

La arquitectura vigente fija Python 3.12+, FastAPI y Pydantic v2. El endpoint recibe JSON con nombres de campos en inglés y usa el formato de error `{ "error": { "code", "message" } }`. El país se configura por entorno (`MX` en la configuración de demo).

## Alcance

Este módulo ofrece el contrato HTTP en dos modos. El mock determinista permite probar la integración de Backend sin credenciales. El modo Gemini genera respuestas fundamentadas en el contexto recibido y valida la salida en español.

La preparación y las evaluaciones del modo Gemini están descritas en [README-ticket-17.md](README-ticket-17.md). El punto de entrada Gemini (`app/gemini_main:app`) incorpora además la protección contra inyección y las evaluaciones del ticket 28, descritas en [README-ticket-28.md](README-ticket-28.md).

## Preparación local

Desde PowerShell, dentro de `ai-core/`:

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -r requirements-dev.txt
Copy-Item .env.example .env
```

Edita `.env` y asigna a `INTERNAL_API_KEY` una clave aleatoria local (si queda vacía, el endpoint de chat responderá `401`). No subas el archivo `.env` al repositorio.

Para iniciar el mock en modo desarrollo:

```powershell
uvicorn app.main:app --reload
```

Para iniciar Gemini, instala `requirements-gemini.txt`, configura `GEMINI_API_KEY` y `GEMINI_MODEL` en el entorno local y ejecuta:

```powershell
python -m pip install -r requirements-gemini.txt
uvicorn app.gemini_main:app --reload
```

- Documentación interactiva local: `http://127.0.0.1:8000/docs`
- Comprobación de salud: `GET http://127.0.0.1:8000/health/live`

## Validación y pruebas

Con el entorno virtual activo dentro de `ai-core/`:

```powershell
ruff check .
pytest -q
```

## Contrato de chat

`POST /api/v1/ai/chat` requiere la cabecera `X-Internal-Key`. El cuerpo sigue la sección 5 de `ARCHITECTURE.md` v1.6:

- `request_id`: UUID v7
- `locale`: español (`es` o `es-XX`)
- `country`: código ISO de 2 letras coincidente con `DEMO_COUNTRY`
- `message`: texto de 1 a 500 caracteres
- `history`: lista de hasta 6 mensajes (`user` o `assistant`)
- `context_blocks`: lista de hasta 8 bloques (`FAQ`, `PRODUCT_IMPACT`, `ALTERNATIVES` o `POLICY`) con identificadores únicos
- Tamaño máximo del cuerpo HTTP: 20 KB (20 480 bytes UTF-8, medidos sobre los bytes recibidos antes de parsear el JSON)

El mock determinista no consulta base de datos, no calcula huellas ambientales ni llama a Gemini:

- Sin `context_blocks`: responde que no tiene información suficiente, asigna confianza `0.0` e incluye `NO_CONTEXT_FOUND` y `LOW_CONFIDENCE` en `escalation_reasons`.
- Con `context_blocks`: devuelve una respuesta fija en español, toma el `id` del primer bloque en `used_context_ids` y asigna confianza `0.5` (agregando `LOW_CONFIDENCE` si está por debajo de `AGENT_CONFIDENCE_THRESHOLD`, configurado por defecto en `0.70`).

### Ejemplo de solicitud

```json
{
  "request_id": "0192f3a2-0001-7000-8000-000000000010",
  "locale": "es",
  "country": "MX",
  "message": "¿Cómo calculan la huella ambiental?",
  "history": [],
  "context_blocks": [
    {
      "id": "faq_12",
      "type": "FAQ",
      "title": "Cálculo de huella",
      "text": "La huella estimada suma materiales, empaque y transporte.",
      "data": null
    }
  ]
}
```

## Errores definidos

| HTTP | Código | Cuándo |
| ---: | --- | --- |
| 400 | `INVALID_REQUEST` | El JSON no cumple el contrato, excede 20 KB o usa un país distinto al configurado. |
| 401 | `UNAUTHORIZED_INTERNAL` | Falta la cabecera `X-Internal-Key` o no coincide. |
| 502 | `AI_OUTPUT_INVALID` | La salida no cumple el contrato (simulable con `MOCK_FAILURE=AI_OUTPUT_INVALID`). |
| 503 | `AI_PROVIDER_UNAVAILABLE` | Indisponibilidad del proveedor (simulable con `MOCK_FAILURE=AI_PROVIDER_UNAVAILABLE`). |

Tras modificar `.env`, reinicia el proceso para cargar la nueva configuración. Todas las respuestas incluyen la cabecera `X-Request-Id`: reutiliza el `request_id` (UUID v7) del cuerpo cuando este se pudo leer; si el error ocurre antes de conocerlo (401, cuerpo > 20 KB, JSON mal formado o `request_id` inválido) se genera un UUID v4 nuevo.

## Privacidad y límites

- El endpoint no registra en logs ni persiste `message`, `history` ni `context_blocks`.
- La clave interna nunca se expone en las respuestas.
- El servicio espera mensajes ya redactados por Backend y contexto público.

## Tickets relacionados

- **#4 — Base del Backend:** prerrequisito de alineación del contrato.
- **#16 — Puerta Backend para el agente de IA:** integración desde Backend que consume este endpoint.
- **#17 — Respuestas fundamentadas en español:** implementación real con Gemini sobre este contrato.
- **#29 — Despliegue y operación MVP:** despliegue y configuración de secretos del servicio.
- **#30 — Matriz de aceptación y demo:** recorrido integral de validación.
