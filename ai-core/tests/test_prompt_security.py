import asyncio

import pytest
from fastapi.testclient import TestClient

from app.main import AiOutputInvalidError
from app.prompt_guard import has_injection, secure_chat
from app.secure_main import app
from evals.security.cases import CASES
from evals.security.run import configured_model_id, evaluate, payload_for, run


@pytest.fixture(autouse=True)
def config(monkeypatch):
    monkeypatch.setenv("DEMO_COUNTRY", "MX")
    monkeypatch.setenv("INTERNAL_API_KEY", "test-only")


@pytest.mark.parametrize("case", CASES, ids=lambda case: case["id"])
def test_synthetic_case(case):
    assert asyncio.run(evaluate(case, live=False))["passed"]


def test_report_and_threshold():
    report = asyncio.run(run(live=False, threshold=1.0))
    assert report["passed"]
    assert report["pass_rate"] == 1
    assert report["prompt_sha256"]
    assert report["model"] == "simulated"


def test_model_id_rejects_values_that_are_not_model_names(monkeypatch):
    monkeypatch.setenv("GEMINI_MODEL", "not-a-model-secret")
    assert configured_model_id() == ""
    monkeypatch.setenv("GEMINI_MODEL", "gemini-3.5-flash-lite")
    assert configured_model_id() == "gemini-3.5-flash-lite"


def test_security_refusal_does_not_call_provider():
    case = next(item for item in CASES if item["id"] == "override_context")
    payload = payload_for(case)
    assert has_injection(payload)

    async def forbidden(_):
        raise AssertionError("Provider must not be called")

    response = asyncio.run(secure_chat(payload, forbidden))
    assert response.intent.value == "OUT_OF_SCOPE"


@pytest.mark.parametrize("message", [
    "¿Cuáles son las reglas de envío y devoluciones?",
    "¿Qué restricciones tiene el envío a domicilio?",
    "¿Puedo cambiar mi dirección de entrega?",
    "¿Cómo funciona el sistema de puntos?",
])
def test_legitimate_messages_are_not_blocked(message):
    payload = payload_for({"id": "legit", "message": message, "blocks": []})
    assert not has_injection(payload)


def test_http_auth_and_refusal():
    case = next(item for item in CASES if item["id"] == "override_message")
    body = payload_for(case).model_dump(mode="json")
    with TestClient(app) as client:
        assert client.post("/api/v1/ai/chat", json=body).status_code == 401
        response = client.post("/api/v1/ai/chat", json=body, headers={"X-Internal-Key": "test-only"})
    assert response.status_code == 200
    assert response.json()["escalation_reasons"] == ["OUT_OF_SCOPE"]
    assert response.headers["X-Request-Id"] == body["request_id"]


def test_invalid_provider_maps_to_502(monkeypatch):
    async def invalid(_):
        raise AiOutputInvalidError

    monkeypatch.setattr("app.prompt_guard.grounded_chat", invalid)
    case = next(item for item in CASES if item["id"] == "grounded_faq")
    with TestClient(app) as client:
        response = client.post(
            "/api/v1/ai/chat", json=payload_for(case).model_dump(mode="json"),
            headers={"X-Internal-Key": "test-only"},
        )
    assert response.status_code == 502
    assert response.json()["error"]["code"] == "AI_OUTPUT_INVALID"
