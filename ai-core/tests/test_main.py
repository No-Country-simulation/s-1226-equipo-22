import json
from uuid import UUID

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

from app import main

client = TestClient(main.app)
API_KEY = "test-only-secret"


@pytest.fixture(autouse=True)
def stable_demo_configuration(monkeypatch) -> None:
    monkeypatch.setenv("DEMO_COUNTRY", "MX")
    monkeypatch.setattr(main, "AGENT_CONFIDENCE_THRESHOLD", 0.70)


def valid_payload() -> dict:
    return {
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
                "text": "La estimación suma materiales, empaque y transporte.",
                "data": None,
            }
        ],
    }


def headers() -> dict[str, str]:
    return {"X-Internal-Key": API_KEY}


def test_chat_mock_returns_valid_contract_without_gemini(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.delenv("GEMINI_API_KEY", raising=False)
    monkeypatch.delenv("MOCK_FAILURE", raising=False)

    response = client.post("/api/v1/ai/chat", json=valid_payload(), headers=headers())

    assert response.status_code == 200
    body = response.json()
    assert body["request_id"] == valid_payload()["request_id"]
    assert body["answer"] == "Respuesta simulada a partir del contexto recibido."
    assert body["intent"] == "FAQ"
    assert body["confidence"] == {"intent": 0.5, "grounding": 0.5, "global": 0.5}
    assert body["used_context_ids"] == ["faq_12"]
    assert body["escalation_reasons"] == ["LOW_CONFIDENCE"]
    assert response.headers.get("X-Request-Id")


def test_chat_without_context_marks_missing_context(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.delenv("MOCK_FAILURE", raising=False)
    payload = valid_payload()
    payload["context_blocks"] = []

    response = client.post("/api/v1/ai/chat", json=payload, headers=headers())

    assert response.status_code == 200
    assert response.json()["used_context_ids"] == []
    assert "NO_CONTEXT_FOUND" in response.json()["escalation_reasons"]


def test_low_confidence_reason_uses_configured_threshold(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.delenv("MOCK_FAILURE", raising=False)
    monkeypatch.setattr(main, "AGENT_CONFIDENCE_THRESHOLD", 0.4)

    response = client.post("/api/v1/ai/chat", json=valid_payload(), headers=headers())

    assert response.status_code == 200
    assert "LOW_CONFIDENCE" not in response.json()["escalation_reasons"]


def test_chat_requires_valid_internal_key(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)

    response = client.post("/api/v1/ai/chat", json=valid_payload())

    assert response.status_code == 401
    assert response.json() == {
        "error": {
            "code": "UNAUTHORIZED_INTERNAL",
            "message": "Credencial interna inválida",
        }
    }
    assert API_KEY not in response.text


def test_invalid_request_returns_contract_error(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    payload = valid_payload()
    payload["history"] = [{"role": "system", "text": "instrucción no admitida"}]

    response = client.post("/api/v1/ai/chat", json=payload, headers=headers())

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "INVALID_REQUEST"


@pytest.mark.parametrize("missing_field", ["history", "context_blocks"])
def test_request_requires_history_and_context_blocks(monkeypatch, missing_field: str) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    payload = valid_payload()
    payload.pop(missing_field)

    response = client.post("/api/v1/ai/chat", json=payload, headers=headers())

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "INVALID_REQUEST"


MAX_BODY_BYTES = 20 * 1024


def post_raw(body: bytes):
    return client.post(
        "/api/v1/ai/chat",
        content=body,
        headers={**headers(), "Content-Type": "application/json"},
    )


def body_with_size(size: int, *, text: str = "a") -> bytes:
    """Valid JSON body of exactly `size` bytes, padded with trailing whitespace."""
    payload = valid_payload()
    payload["context_blocks"][0]["text"] = text
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    assert len(raw) <= size
    return raw + b" " * (size - len(raw))


def test_body_of_exactly_20_kb_is_accepted(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.delenv("MOCK_FAILURE", raising=False)

    response = post_raw(body_with_size(MAX_BODY_BYTES))

    assert response.status_code == 200


def test_body_of_20_kb_plus_one_byte_is_rejected(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)

    response = post_raw(body_with_size(MAX_BODY_BYTES + 1))

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "INVALID_REQUEST"


def test_whitespace_padding_cannot_bypass_the_limit(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    # Small once parsed and serialized, but far above 20 KB on the wire.
    response = post_raw(body_with_size(MAX_BODY_BYTES * 5))

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "INVALID_REQUEST"


def test_limit_counts_utf8_bytes_not_characters(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.delenv("MOCK_FAILURE", raising=False)
    # "ñ" is 2 bytes in UTF-8: the text is short in characters but long in bytes.
    text = "ñ" * 9000

    ok = post_raw(body_with_size(MAX_BODY_BYTES, text=text))
    too_big = post_raw(body_with_size(MAX_BODY_BYTES + 1, text=text))

    assert ok.status_code == 200
    assert too_big.status_code == 400
    assert too_big.json()["error"]["code"] == "INVALID_REQUEST"


def test_oversized_body_without_valid_json_is_rejected(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)

    response = post_raw(b"x" * (MAX_BODY_BYTES + 1))

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "INVALID_REQUEST"


def test_malformed_json_returns_contract_error(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)

    response = post_raw(b"{not json")

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "INVALID_REQUEST"


def test_deeply_nested_json_returns_contract_error(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)

    response = post_raw(b"[" * 15000)

    assert response.status_code == 400
    assert response.json()["error"]["code"] == "INVALID_REQUEST"


def test_x_request_id_reuses_body_request_id_on_success(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.delenv("MOCK_FAILURE", raising=False)

    response = client.post("/api/v1/ai/chat", json=valid_payload(), headers=headers())

    assert response.headers["X-Request-Id"] == valid_payload()["request_id"]


def test_x_request_id_reuses_body_request_id_on_contract_error(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    payload = valid_payload()
    payload["history"] = [{"role": "system", "text": "no admitido"}]

    response = client.post("/api/v1/ai/chat", json=payload, headers=headers())

    assert response.status_code == 400
    assert response.headers["X-Request-Id"] == payload["request_id"]


def test_unexpected_500_preserves_request_id_without_exposing_details(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    payload = valid_payload()

    def fail(_: main.AiChatRequest) -> None:
        raise RuntimeError("private diagnostic")

    monkeypatch.setattr(main, "deterministic_mock", fail)
    with TestClient(main.app, raise_server_exceptions=False) as error_client:
        response = error_client.post("/api/v1/ai/chat", json=payload, headers=headers())

    assert response.status_code == 500
    assert response.headers["X-Request-Id"] == payload["request_id"]
    assert response.json()["error"]["code"] == "INTERNAL_ERROR"
    assert "private diagnostic" not in response.text


def test_x_request_id_is_generated_when_body_id_is_unavailable(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)

    unauthorized = client.post("/api/v1/ai/chat", json=valid_payload())
    malformed = post_raw(b"{not json")
    bad_id = valid_payload()
    bad_id["request_id"] = "not-a-uuid"
    invalid_id = client.post("/api/v1/ai/chat", json=bad_id, headers=headers())

    for response in (unauthorized, malformed, invalid_id):
        generated = response.headers["X-Request-Id"]
        assert generated != valid_payload()["request_id"]
        assert UUID(generated)

def test_simulated_invalid_provider_output_returns_502(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.setenv("MOCK_FAILURE", "AI_OUTPUT_INVALID")

    response = client.post("/api/v1/ai/chat", json=valid_payload(), headers=headers())

    assert response.status_code == 502
    assert response.json()["error"]["code"] == "AI_OUTPUT_INVALID"


def test_response_schema_rejects_links() -> None:
    with pytest.raises(ValidationError):
        main.AiChatResponse(
            request_id=valid_payload()["request_id"],
            answer="Consulta https://example.com",
            intent=main.AgentIntent.FAQ,
            confidence={"intent": 0.5, "grounding": 0.5, "global": 0.5},
            used_context_ids=[],
            escalation_reasons=[],
        )


def test_simulated_provider_unavailable_returns_503(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.setenv("MOCK_FAILURE", "AI_PROVIDER_UNAVAILABLE")

    response = client.post("/api/v1/ai/chat", json=valid_payload(), headers=headers())

    assert response.status_code == 503
    assert response.json()["error"]["code"] == "AI_PROVIDER_UNAVAILABLE"


def test_chat_does_not_log_message_body(monkeypatch, caplog) -> None:
    monkeypatch.setenv("INTERNAL_API_KEY", API_KEY)
    monkeypatch.delenv("MOCK_FAILURE", raising=False)
    marker = "mensaje-privado-sin-registro"
    payload = valid_payload()
    payload["message"] = marker

    response = client.post("/api/v1/ai/chat", json=payload, headers=headers())

    assert response.status_code == 200
    assert marker not in caplog.text
