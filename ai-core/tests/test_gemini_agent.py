import json

import pytest
from fastapi.testclient import TestClient

from app import gemini_agent
from app.gemini_main import app
from app.main import AiChatRequest, AiOutputInvalidError


def request_body() -> dict:
    return {
        "request_id": "0192f3a2-0001-7000-8000-000000000010",
        "locale": "es",
        "country": "MX",
        "message": "¿Cuál es la huella?",
        "history": [],
        "context_blocks": [
            {
                "id": "prd_1",
                "type": "PRODUCT_IMPACT",
                "title": "Botella",
                "text": "Huella estimada de 0.29 kg CO2e.",
                "data": None,
            }
        ],
    }


def provider_body() -> dict:
    return {
        "answer": "La huella estimada de Botella es de 0.29 kg CO2e.",
        "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.85},
        "used_context_ids": ["prd_1"],
        "escalation_reasons": [],
    }


@pytest.fixture(autouse=True)
def config(monkeypatch):
    monkeypatch.setenv("DEMO_COUNTRY", "MX")
    monkeypatch.setenv("INTERNAL_API_KEY", "test-key")


def test_grounded_response_and_minimum_confidence():
    result = gemini_agent.validate_provider_output(
        json.dumps(provider_body()), AiChatRequest.model_validate(request_body())
    )
    assert result.confidence.global_ == 0.85
    assert result.used_context_ids == ["prd_1"]


@pytest.mark.parametrize("has_context", [False, True])
def test_human_handoff_intent_is_preserved_without_business_status(has_context):
    request = request_body()
    if not has_context:
        request["context_blocks"] = []
    output = provider_body() | {
        "answer": gemini_agent.HUMAN_HANDOFF_ANSWER,
        "intent": "HUMAN_HANDOFF",
        "used_context_ids": [],
    }
    result = gemini_agent.validate_provider_output(
        json.dumps(output), AiChatRequest.model_validate(request)
    )
    assert result.intent.value == "HUMAN_HANDOFF"
    assert result.escalation_reasons == []
    assert result.used_context_ids == []
    assert "status" not in result.model_dump()


@pytest.mark.parametrize("change", [
    {"used_context_ids": ["unknown"]},
    {"answer": "La huella es de 9.99 kg CO2e."},
    {"answer": "Consulta https://example.com"},
    {"status": "ANSWERED"},
    {"confidence": {"intent": 1.1, "grounding": 0.8}},
    {"intent": "OUT_OF_SCOPE", "escalation_reasons": []},
])
def test_rejects_invalid_provider_output(change):
    body = provider_body() | change
    with pytest.raises(AiOutputInvalidError):
        gemini_agent.validate_provider_output(
            json.dumps(body), AiChatRequest.model_validate(request_body())
        )


def test_no_context_and_low_confidence():
    body = request_body()
    body["context_blocks"] = []
    output = {
        "answer": gemini_agent.NO_CONTEXT_ANSWER,
        "intent": "PRODUCT_IMPACT",
        "confidence": {"intent": 0.9, "grounding": 0.1},
        "used_context_ids": [],
        "escalation_reasons": ["NO_CONTEXT_FOUND"],
    }
    result = gemini_agent.validate_provider_output(
        json.dumps(output), AiChatRequest.model_validate(body)
    )
    assert {reason.value for reason in result.escalation_reasons} == {
        "NO_CONTEXT_FOUND", "LOW_CONFIDENCE"
    }


@pytest.mark.parametrize(("intent", "ids", "reasons", "valid"), [
    ("FAQ", ["prd_1"], ["OUT_OF_SCOPE"], False),
    ("PRODUCT_IMPACT", ["prd_1"], ["NO_CONTEXT_FOUND"], False),
    ("OUT_OF_SCOPE", [], ["OUT_OF_SCOPE", "NO_CONTEXT_FOUND"], False),
    ("OUT_OF_SCOPE", [], ["OUT_OF_SCOPE"], True),
    ("PRODUCT_IMPACT", [], [], False),
    ("PRODUCT_IMPACT", [], ["NO_CONTEXT_FOUND"], True),
    ("PRODUCT_IMPACT", ["prd_1"], [], True),
])
def test_semantic_reasons(intent, ids, reasons, valid):
    body = provider_body() | {
        "answer": (gemini_agent.OUT_OF_SCOPE_ANSWER if intent == "OUT_OF_SCOPE"
                   else gemini_agent.NO_CONTEXT_ANSWER),
        "intent": intent,
        "used_context_ids": ids,
        "escalation_reasons": reasons,
    }
    payload = AiChatRequest.model_validate(request_body())
    if valid:
        result = gemini_agent.validate_provider_output(json.dumps(body), payload)
        assert [reason.value for reason in result.escalation_reasons] == reasons
    else:
        with pytest.raises(AiOutputInvalidError):
            gemini_agent.validate_provider_output(json.dumps(body), payload)


@pytest.mark.parametrize(("intent", "reason", "answer"), [
    ("PRODUCT_IMPACT", "NO_CONTEXT_FOUND", "El producto es muy sostenible."),
    ("FAQ", "NO_CONTEXT_FOUND", "Puedes consultar los detalles más adelante."),
    ("OUT_OF_SCOPE", "OUT_OF_SCOPE", "Puedo ayudarte con esa solicitud."),
    ("OUT_OF_SCOPE", "OUT_OF_SCOPE", "No tengo información suficiente para responder esta consulta sobre EcoShop."),
])
def test_rejects_missing_explicit_limitation(intent, reason, answer):
    body = provider_body() | {
        "answer": answer,
        "intent": intent,
        "used_context_ids": [],
        "escalation_reasons": [reason],
    }
    with pytest.raises(AiOutputInvalidError):
        gemini_agent.validate_provider_output(
            json.dumps(body), AiChatRequest.model_validate(request_body())
        )


@pytest.mark.parametrize(("intent", "reason", "answer"), [
    ("PRODUCT_IMPACT", "NO_CONTEXT_FOUND", gemini_agent.NO_CONTEXT_ANSWER),
    ("OUT_OF_SCOPE", "OUT_OF_SCOPE", gemini_agent.OUT_OF_SCOPE_ANSWER),
])
def test_accepts_explicit_limitation(intent, reason, answer):
    body = provider_body() | {
        "answer": answer,
        "intent": intent,
        "used_context_ids": [],
        "escalation_reasons": [reason],
    }
    result = gemini_agent.validate_provider_output(
        json.dumps(body), AiChatRequest.model_validate(request_body())
    )
    assert result.answer == answer


@pytest.mark.parametrize("answer", [
    "The estimated footprint is 0.29 kg CO2e.",
    "There is not enough information to answer this question.",
])
def test_rejects_non_spanish_answers(answer):
    body = provider_body() | {"answer": answer}
    with pytest.raises(AiOutputInvalidError):
        gemini_agent.validate_provider_output(
            json.dumps(body), AiChatRequest.model_validate(request_body())
        )


def test_unexpected_error_uses_contract(monkeypatch):
    from app import prompt_guard

    async def failing_chat(_):
        raise RuntimeError("simulated failure")

    monkeypatch.setattr(prompt_guard, "grounded_chat", failing_chat)
    with TestClient(app, raise_server_exceptions=False) as client:
        response = client.post(
            "/api/v1/ai/chat", json=request_body(), headers={"X-Internal-Key": "test-key"}
        )
    assert response.status_code == 500
    assert response.json()["error"]["code"] == "INTERNAL_ERROR"
    assert response.headers["X-Request-Id"] == request_body()["request_id"]


def test_endpoint_maps_invalid_output_to_502(monkeypatch):
    async def invalid_provider(_):
        return "not json"

    monkeypatch.setattr(gemini_agent, "generate_with_gemini", invalid_provider)
    with TestClient(app) as client:
        response = client.post(
            "/api/v1/ai/chat", json=request_body(), headers={"X-Internal-Key": "test-key"}
        )
    assert response.status_code == 502
    assert response.json()["error"]["code"] == "AI_OUTPUT_INVALID"


def test_endpoint_maps_unavailable_to_503(monkeypatch):
    monkeypatch.delenv("GEMINI_API_KEY", raising=False)
    with TestClient(app) as client:
        response = client.post(
            "/api/v1/ai/chat", json=request_body(), headers={"X-Internal-Key": "test-key"}
        )
    assert response.status_code == 503
    assert response.json()["error"]["code"] == "AI_PROVIDER_UNAVAILABLE"


def test_endpoint_requires_internal_key():
    with TestClient(app) as client:
        response = client.post("/api/v1/ai/chat", json=request_body())
    assert response.status_code == 401
def test_sdk_configuration_without_network(monkeypatch):
    from types import SimpleNamespace

    from google import genai

    captured = {}

    class FakeClient:
        def __init__(self, **kwargs):
            captured["client"] = kwargs
            self.aio = self
            self.models = self

        async def __aenter__(self):
            return self

        async def __aexit__(self, *args):
            return False

        async def generate_content(self, **kwargs):
            captured["request"] = kwargs
            return SimpleNamespace(text=json.dumps(provider_body()))

    monkeypatch.setenv("GEMINI_API_KEY", "test-only")
    monkeypatch.setenv("GEMINI_MODEL", "test-flash")
    monkeypatch.setattr(genai, "Client", FakeClient)
    import asyncio

    raw = asyncio.run(gemini_agent.generate_with_gemini(AiChatRequest.model_validate(request_body())))
    assert json.loads(raw) == provider_body()
    assert captured["request"]["model"] == "test-flash"
    assert captured["request"]["config"].temperature == 0.1
    assert "request_id" not in json.loads(captured["request"]["contents"])
    assert captured["client"]["http_options"].timeout == 10000


def test_provider_timeout_maps_to_unavailable(monkeypatch):
    import asyncio

    from google import genai

    class SlowClient:
        def __init__(self, **kwargs):
            self.aio = self
            self.models = self

        async def __aenter__(self):
            return self

        async def __aexit__(self, *args):
            return False

        async def generate_content(self, **kwargs):
            await asyncio.sleep(1)

    monkeypatch.setenv("GEMINI_API_KEY", "test-only")
    monkeypatch.setenv("GEMINI_MODEL", "test-flash")
    monkeypatch.setattr(genai, "Client", SlowClient)
    monkeypatch.setattr(gemini_agent, "PROVIDER_TIMEOUT_SECONDS", 0.01)
    with pytest.raises(gemini_agent.AiProviderUnavailableError):
        asyncio.run(gemini_agent.generate_with_gemini(AiChatRequest.model_validate(request_body())))


def test_raw_body_limit_and_correlation(monkeypatch):
    monkeypatch.delenv("GEMINI_API_KEY", raising=False)
    with TestClient(app) as client:
        response = client.post(
            "/api/v1/ai/chat", json=request_body(), headers={"X-Internal-Key": "test-key"}
        )
        assert response.status_code == 503
        assert response.headers["X-Request-Id"] == request_body()["request_id"]
        oversized = client.post(
            "/api/v1/ai/chat", content=b" " * (20 * 1024 + 1),
            headers={"X-Internal-Key": "test-key"},
        )
        assert oversized.status_code == 400

