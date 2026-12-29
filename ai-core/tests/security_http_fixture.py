"""Fixture HTTP local para el contrato Java–seguridad del #28. Nunca llama al proveedor externo."""

import asyncio
import json

from app import prompt_guard
from app.gemini_agent import validate_provider_output
from app.main import AiProviderUnavailableError
from app.secure_main import app as secure_app


async def simulated_provider(payload):
    if payload.message == "Salida inválida":
        return validate_provider_output("not json", payload)
    if payload.message == "Proveedor no disponible":
        raise AiProviderUnavailableError
    if payload.message == "Respuesta lenta":
        await asyncio.sleep(10)
    return validate_provider_output(json.dumps({
        "answer": "La huella estimada de Botella es de 0.29 kg CO2e.",
        "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.85},
        "used_context_ids": ["prd_1"],
        "escalation_reasons": [],
    }), payload)


# secure_chat resolves its default provider from this module, so the guard keeps running first.
prompt_guard.grounded_chat = simulated_provider
app = secure_app
