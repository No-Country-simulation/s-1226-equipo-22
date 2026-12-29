import json

import pytest

from app.gemini_agent import validate_provider_output
from app.main import AiChatRequest, AiOutputInvalidError


def request_with_footprint(*, text="Huella estimada de 0.29 kg CO2e.", data=None):
    return AiChatRequest.model_validate({
        "request_id": "0192f3a2-0001-7000-8000-000000000010",
        "locale": "es",
        "country": "MX",
        "message": "¿Cuál es la huella de la botella?",
        "history": [],
        "context_blocks": [{
            "id": "prd_1",
            "type": "PRODUCT_IMPACT",
            "title": "Botella",
            "text": text,
            "data": data,
        }],
    })


def provider_output(answer):
    return json.dumps({
        "answer": answer,
        "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.9},
        "used_context_ids": ["prd_1"],
        "escalation_reasons": [],
    })


@pytest.mark.parametrize("answer", [
    "La huella de Botella es 0.29 kg CO2e.",
    "La huella de Botella es 0,29 kg de CO₂e.",
    "La huella de Botella es 0,29 kilogramos de CO2e.",
    "La huella de Botella es 0.29.",
])
def test_accepts_supported_footprint(answer):
    result = validate_provider_output(provider_output(answer), request_with_footprint())
    assert result.answer == answer


@pytest.mark.parametrize("answer", [
    "La huella de Botella es 999 kg CO2e.",
    "La huella de Botella es 999 kg de CO2e.",
    "La huella de Botella es 999 kilogramos de CO2e.",
    "La huella de Botella es 999.",
    "La huella de Botella es nueve kg CO2e.",
    "La huella de Botella es mil kilogramos de CO2e.",
    "La huella de Botella es un kilogramo de CO2e.",
])
def test_rejects_unsupported_footprint(answer):
    with pytest.raises(AiOutputInvalidError):
        validate_provider_output(provider_output(answer), request_with_footprint())


def test_accepts_structured_footprint():
    payload = request_with_footprint(text="Botella reutilizable.", data={
        "impact": {"footprint_kg_co2e": "0.29"},
    })
    response = validate_provider_output(provider_output("La huella de Botella es 0.29 kg CO2e."), payload)
    assert "0.29" in response.answer


@pytest.mark.parametrize("answer", [
    "La huella de Botella es 750 kg CO2e.",
    "La huella de Botella asciende a 750.",
])
def test_unrelated_number_does_not_support_footprint(answer):
    payload = request_with_footprint(data={"volume_ml": 750})
    with pytest.raises(AiOutputInvalidError):
        validate_provider_output(provider_output(answer), payload)


def test_number_requires_cited_context():
    raw = json.loads(provider_output("La huella es 0.29 kg CO2e."))
    raw["used_context_ids"] = []
    raw["escalation_reasons"] = ["NO_CONTEXT_FOUND"]
    with pytest.raises(AiOutputInvalidError):
        validate_provider_output(json.dumps(raw), request_with_footprint())


@pytest.mark.parametrize("answer", [
    "La huella es de 0.29 kg CO2e.",
    "La huella asciende a 0.29.",
    "Su huella estimada es de 0.29 kg CO2e.",
])
def test_single_product_requires_explicit_name(answer):
    with pytest.raises(AiOutputInvalidError):
        validate_provider_output(provider_output(answer), request_with_footprint())
