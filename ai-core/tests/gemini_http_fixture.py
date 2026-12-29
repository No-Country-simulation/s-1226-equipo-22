"""Fixture HTTP local para el contrato Java–Gemini. Nunca llama al proveedor externo."""

import asyncio
import json

from app import gemini_agent
from app.gemini_main import app as gemini_app
from app.main import AiProviderUnavailableError


async def simulated_provider(payload):
    if payload.message == "Quiero hablar con una persona":
        return json.dumps({
            "answer": gemini_agent.HUMAN_HANDOFF_ANSWER,
            "intent": "HUMAN_HANDOFF",
            "confidence": {"intent": 0.9, "grounding": 0.9},
            "used_context_ids": [],
            "escalation_reasons": [],
        })
    if payload.message == "Salida inválida":
        return "not json"
    if payload.message == "Proveedor no disponible":
        raise AiProviderUnavailableError
    if payload.message == "Respuesta lenta":
        await asyncio.sleep(10)
    return json.dumps({
        "answer": "La huella estimada de Botella es de 0.29 kg CO2e.",
        "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.85},
        "used_context_ids": ["prd_1"],
        "escalation_reasons": [],
    })


gemini_agent.generate_with_gemini = simulated_provider
app = gemini_app
