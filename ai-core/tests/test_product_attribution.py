import json

import pytest

from app.gemini_agent import validate_provider_output
from app.main import AiChatRequest, AiOutputInvalidError


def validate(answer, ids=None):
    payload = AiChatRequest.model_validate({
        "request_id": "0192f3a2-0001-7000-8000-000000000010",
        "locale": "es", "country": "MX", "message": "Compara las huellas.",
        "history": [],
        "context_blocks": [
            {"id": "prd_a", "type": "PRODUCT_IMPACT", "title": "Producto A",
             "text": "Huella estimada de 0.29 kg CO2e.",
             "data": {"footprint_kg_co2e": "0.29", "category_baseline_kg_co2e": "0.51"}},
            {"id": "prd_b", "type": "ALTERNATIVES", "title": "Producto B",
             "text": "Huella estimada de 0.51 kg CO2e.",
             "data": {"footprint_kg_co2e": "0.51"}},
        ],
    })
    output = {
        "answer": answer, "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.85},
        "used_context_ids": ids or ["prd_a", "prd_b"], "escalation_reasons": [],
    }
    return validate_provider_output(json.dumps(output), payload)


def test_accepts_separately_attributed_footprints():
    answer = ("El Producto A tiene una huella de 0.29 kg CO2e. "
              "El Producto B tiene una huella de 0.51 kg CO2e.")
    assert validate(answer).answer == answer


@pytest.mark.parametrize("answer", [
    "El Producto A tiene una huella de 0.51 kg CO2e.",
    "El Producto B tiene una huella de 0.29 kg CO2e.",
    "La huella es de 0.51 kg CO2e.",
    "El Producto A y el Producto B tienen una huella de 0.29 kg CO2e.",
])
def test_rejects_wrong_or_ambiguous_attribution(answer):
    with pytest.raises(AiOutputInvalidError):
        validate(answer)


def test_category_baseline_does_not_support_product_footprint():
    with pytest.raises(AiOutputInvalidError):
        validate("La huella del Producto A es de 0.51 kg CO2e.", ["prd_a"])


def test_rejects_uncited_product_and_unitless_wrong_attribution():
    with pytest.raises(AiOutputInvalidError):
        validate("El Producto A tiene una huella de 0.51 kg CO2e.", ["prd_b"])
    with pytest.raises(AiOutputInvalidError):
        validate("La huella del Producto A es 0.51.", ["prd_a", "prd_b"])
