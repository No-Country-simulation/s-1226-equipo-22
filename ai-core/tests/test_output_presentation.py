import json

import pytest

from app.gemini_agent import validate_provider_output
from app.main import AiChatRequest, AiOutputInvalidError


def validate_answer(answer, title="Botella"):
    payload = AiChatRequest.model_validate({
        "request_id": "0192f3a2-0001-7000-8000-000000000010",
        "locale": "es",
        "country": "MX",
        "message": "¿Qué producto es?",
        "history": [],
        "context_blocks": [{
            "id": "prd_1", "type": "PRODUCT_IMPACT", "title": title,
            "text": "Huella estimada de 0.29 kg CO2e.", "data": None,
        }],
    })
    output = {
        "answer": answer,
        "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.85},
        "used_context_ids": ["prd_1"],
        "escalation_reasons": [],
    }
    return validate_provider_output(json.dumps(output), payload)


@pytest.mark.parametrize("answer", [
    "<p>La huella estimada es de 0.29 kg CO2e.</p>",
    "<strong>La huella estimada es de 0.29 kg CO2e.</strong>",
    "**La huella estimada es de 0.29 kg CO2e.**",
    "_La huella estimada es de 0.29 kg CO2e._",
    "`La huella estimada es de 0.29 kg CO2e.`",
    "# Huella estimada",
    "- La huella estimada es de 0.29 kg CO2e.",
    "1. La huella estimada es de 0.29 kg CO2e.",
    "> La huella estimada es de 0.29 kg CO2e.",
    "[Huella estimada](https://example.com)",
])
def test_rejects_formatted_output(answer):
    with pytest.raises(AiOutputInvalidError):
        validate_answer(answer)


@pytest.mark.parametrize(("answer", "title"), [
    ("Botella.", "Botella"),
    ("EcoBottle Pro", "EcoBottle Pro"),
    ("Huella de carbono.", "Botella"),
    ("Análisis de ciclo de vida.", "Botella"),
    ("Dióxido de carbono equivalente.", "Botella"),
    ("Sí.", "Botella"),
])
def test_accepts_short_spanish_terms_and_cited_product_names(answer, title):
    assert validate_answer(answer, title).answer == answer


@pytest.mark.parametrize("answer", ["Yes.", "The footprint is low.", "UnknownProduct"])
def test_does_not_accept_unrelated_short_english(answer):
    with pytest.raises(AiOutputInvalidError):
        validate_answer(answer)


def test_accepts_plain_text_with_decimal():
    answer = "La huella estimada de Botella es de 0.29 kg CO2e."
    assert validate_answer(answer).answer == answer
