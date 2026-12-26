from __future__ import annotations

import hmac
import json
import os
import re
from enum import Enum
from typing import Annotated, Any
from uuid import UUID, uuid4

from dotenv import load_dotenv
from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    StringConstraints,
    ValidationError,
    field_validator,
    model_validator,
)

load_dotenv()

app = FastAPI(title="EcoShop AI Core", version="0.2.0")

_ALLOWED_MOCK_FAILURES = {"", "AI_OUTPUT_INVALID", "AI_PROVIDER_UNAVAILABLE"}
_mock_failure = os.getenv("MOCK_FAILURE", "").strip().upper()
if _mock_failure not in _ALLOWED_MOCK_FAILURES:
    raise RuntimeError(
        "MOCK_FAILURE must be empty, AI_OUTPUT_INVALID, or AI_PROVIDER_UNAVAILABLE"
    )

try:
    AGENT_CONFIDENCE_THRESHOLD = float(os.getenv("AGENT_CONFIDENCE_THRESHOLD", "0.70"))
except ValueError as exc:
    raise RuntimeError("AGENT_CONFIDENCE_THRESHOLD must be a number between 0 and 1") from exc
if not 0 <= AGENT_CONFIDENCE_THRESHOLD <= 1:
    raise RuntimeError("AGENT_CONFIDENCE_THRESHOLD must be a number between 0 and 1")


MAX_BODY_BYTES = 20 * 1024


class InvalidRequestError(Exception):
    """The HTTP request does not satisfy the shared AI Core contract."""


def _is_uuid_v7(value: Any) -> bool:
    try:
        return isinstance(value, str) and UUID(value).version == 7
    except ValueError:
        return False


@app.middleware("http")
async def add_request_id_header(request: Request, call_next: Any):
    """Add X-Request-Id, correlated with the body request_id whenever it is known.

    The route stores the body `request_id` in `request.state` once the raw body is
    available. Errors raised before that point (401, oversized body, malformed JSON,
    invalid UUID) have no trustworthy body id, so a new UUID v4 is generated.
    """
    response = await call_next(request)
    request_id = getattr(request.state, "request_id", None) or str(uuid4())
    response.headers["X-Request-Id"] = request_id
    return response


async def read_limited_body(request: Request) -> bytes:
    """Read the raw HTTP body, rejecting anything above 20 KB before parsing it."""
    content_length = request.headers.get("content-length")
    if content_length is not None:
        try:
            if int(content_length) > MAX_BODY_BYTES:
                raise InvalidRequestError
        except ValueError as exc:
            raise InvalidRequestError from exc

    body = bytearray()
    async for chunk in request.stream():
        body.extend(chunk)
        if len(body) > MAX_BODY_BYTES:
            raise InvalidRequestError
    return bytes(body)

NonEmptyText = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]
CountryCode = Annotated[str, StringConstraints(pattern=r"^[A-Z]{2}$")]


class HistoryRole(str, Enum):
    USER = "user"
    ASSISTANT = "assistant"


class ContextBlockType(str, Enum):
    FAQ = "FAQ"
    PRODUCT_IMPACT = "PRODUCT_IMPACT"
    ALTERNATIVES = "ALTERNATIVES"
    POLICY = "POLICY"


class AgentIntent(str, Enum):
    FAQ = "FAQ"
    PRODUCT_IMPACT = "PRODUCT_IMPACT"
    ALTERNATIVES = "ALTERNATIVES"
    HUMAN_HANDOFF = "HUMAN_HANDOFF"
    OUT_OF_SCOPE = "OUT_OF_SCOPE"


class EscalationReason(str, Enum):
    LOW_CONFIDENCE = "LOW_CONFIDENCE"
    NO_CONTEXT_FOUND = "NO_CONTEXT_FOUND"
    OUT_OF_SCOPE = "OUT_OF_SCOPE"


class AiOutputInvalidError(Exception):
    """The configured model/provider returned unusable structured output."""


class AiProviderUnavailableError(Exception):
    """The configured model provider is unavailable, out of quota, or timed out."""


class HistoryItem(BaseModel):
    model_config = ConfigDict(extra="forbid")

    role: HistoryRole
    text: NonEmptyText


class ContextBlock(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: NonEmptyText
    type: ContextBlockType
    title: NonEmptyText
    text: NonEmptyText
    data: dict[str, Any] | None = Field(...)


class AiChatRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    request_id: str
    locale: str = Field(pattern=r"^es(?:-[A-Za-z]{2})?$")
    country: CountryCode
    message: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=500)]
    history: list[HistoryItem] = Field(..., max_length=6)
    # Backend can send up to 4 FAQ blocks, 1 product impact, and 3 alternatives.
    context_blocks: list[ContextBlock] = Field(..., max_length=8)

    @field_validator("request_id")
    @classmethod
    def request_id_must_be_uuid_v7(cls, value: str) -> str:
        try:
            parsed = UUID(value)
        except ValueError as exc:
            raise ValueError("request_id must be a UUID v7") from exc
        if parsed.version != 7:
            raise ValueError("request_id must be a UUID v7")
        return value

    @model_validator(mode="after")
    def validate_demo_country_and_context_ids(self) -> AiChatRequest:
        configured_country = os.getenv("DEMO_COUNTRY", "MX").upper()
        if self.country != configured_country:
            raise ValueError("country must match the configured demo country")

        context_ids = [block.id for block in self.context_blocks]
        if len(context_ids) != len(set(context_ids)):
            raise ValueError("context block ids must be unique")
        return self


class Confidence(BaseModel):
    model_config = ConfigDict(populate_by_name=True, extra="forbid")

    intent: float = Field(ge=0, le=1)
    grounding: float = Field(ge=0, le=1)
    global_: float = Field(alias="global", ge=0, le=1)

    @model_validator(mode="after")
    def global_is_minimum(self) -> Confidence:
        if self.global_ != min(self.intent, self.grounding):
            raise ValueError("global confidence must be the minimum of intent and grounding")
        return self


class AiChatResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    request_id: NonEmptyText
    answer: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=1200)]
    intent: AgentIntent
    confidence: Confidence
    used_context_ids: list[str]
    escalation_reasons: list[EscalationReason]

    @field_validator("answer")
    @classmethod
    def answer_must_be_plain_text_without_links(cls, value: str) -> str:
        if re.search(
            r"<[^>]+>|(?:https?|ftp)://|www\.|\[[^\]]+\]\([^)]*\)",
            value,
            flags=re.IGNORECASE,
        ):
            raise ValueError("answer must not contain HTML or links")
        return value


def require_internal_key(
    x_internal_key: str | None = Header(default=None, alias="X-Internal-Key"),
) -> None:
    configured_key = os.getenv("INTERNAL_API_KEY", "")
    if not configured_key or not x_internal_key or not hmac.compare_digest(
        configured_key, x_internal_key
    ):
        raise HTTPException(
            status_code=401,
            detail={
                "code": "UNAUTHORIZED_INTERNAL",
                "message": "Credencial interna inválida",
            },
        )


@app.exception_handler(InvalidRequestError)
@app.exception_handler(RequestValidationError)
async def request_validation_error_handler(_: Request, __: Exception) -> JSONResponse:
    # Do not return the submitted body or validation values to the caller.
    return JSONResponse(
        status_code=400,
        content={
            "error": {
                "code": "INVALID_REQUEST",
                "message": "La solicitud no cumple el contrato",
            }
        },
    )


@app.exception_handler(HTTPException)
async def http_error_handler(_: Request, exc: HTTPException) -> JSONResponse:
    detail = (
        exc.detail
        if isinstance(exc.detail, dict)
        else {"code": "HTTP_ERROR", "message": str(exc.detail)}
    )
    return JSONResponse(status_code=exc.status_code, content={"error": detail}, headers=exc.headers)


@app.exception_handler(Exception)
async def unexpected_error_handler(request: Request, _: Exception) -> JSONResponse:
    request_id = getattr(request.state, "request_id", None) or str(uuid4())
    return JSONResponse(
        status_code=500,
        content={"error": {"code": "INTERNAL_ERROR", "message": "Error interno del servidor"}},
        headers={"X-Request-Id": request_id},
    )


@app.exception_handler(AiOutputInvalidError)
async def ai_output_invalid_handler(_: Request, __: AiOutputInvalidError) -> JSONResponse:
    return JSONResponse(
        status_code=502,
        content={
            "error": {
                "code": "AI_OUTPUT_INVALID",
                "message": "El proveedor de IA no devolvió una respuesta válida",
            }
        },
    )


@app.exception_handler(AiProviderUnavailableError)
async def ai_provider_unavailable_handler(
    _: Request, __: AiProviderUnavailableError
) -> JSONResponse:
    return JSONResponse(
        status_code=503,
        content={
            "error": {
                "code": "AI_PROVIDER_UNAVAILABLE",
                "message": "El proveedor de IA no está disponible",
            }
        },
    )


def deterministic_mock(payload: AiChatRequest) -> AiChatResponse:
    """Stable contract stub; it does not call Gemini or invent store facts."""
    simulated_failure = os.getenv("MOCK_FAILURE", "").strip().upper()
    if simulated_failure == "AI_OUTPUT_INVALID":
        raise AiOutputInvalidError
    if simulated_failure == "AI_PROVIDER_UNAVAILABLE":
        raise AiProviderUnavailableError
    if not payload.context_blocks:
        answer = "No tengo información suficiente en el contexto recibido para responder sobre EcoShop."
        intent = AgentIntent.FAQ
        used_context_ids: list[str] = []
        reasons = [EscalationReason.NO_CONTEXT_FOUND]
        confidence_value = 0.0
    else:
        block = payload.context_blocks[0]
        intent_by_type = {
            ContextBlockType.FAQ: AgentIntent.FAQ,
            ContextBlockType.PRODUCT_IMPACT: AgentIntent.PRODUCT_IMPACT,
            ContextBlockType.ALTERNATIVES: AgentIntent.ALTERNATIVES,
            ContextBlockType.POLICY: AgentIntent.FAQ,
        }
        # A fixed Spanish placeholder keeps the contract valid without interpreting context.
        answer = "Respuesta simulada a partir del contexto recibido."
        intent = intent_by_type[block.type]
        used_context_ids = [block.id]
        reasons = []
        confidence_value = 0.5

    if confidence_value < AGENT_CONFIDENCE_THRESHOLD:
        reasons.append(EscalationReason.LOW_CONFIDENCE)

    try:
        response = AiChatResponse(
            request_id=payload.request_id,
            answer=answer,
            intent=intent,
            confidence=Confidence(
                intent=confidence_value,
                grounding=confidence_value,
                **{"global": confidence_value},
            ),
            used_context_ids=used_context_ids,
            escalation_reasons=reasons,
        )
    except ValidationError as exc:
        raise AiOutputInvalidError from exc

    allowed_context_ids = {block.id for block in payload.context_blocks}
    if response.request_id != payload.request_id or not set(response.used_context_ids).issubset(
        allowed_context_ids
    ):
        raise AiOutputInvalidError
    return response


@app.get("/health/live")
async def health_live() -> dict[str, str]:
    return {"status": "ok"}


@app.post(
    "/api/v1/ai/chat",
    response_model=AiChatResponse,
    dependencies=[Depends(require_internal_key)],
)
async def ai_chat(request: Request) -> AiChatResponse:
    body = await read_limited_body(request)
    try:
        raw = json.loads(body)
    except (ValueError, RecursionError) as exc:
        # Malformed JSON, invalid UTF-8, or nesting deep enough to exhaust the parser.
        raise InvalidRequestError from exc
    candidate_id = raw.get("request_id") if isinstance(raw, dict) else None
    if _is_uuid_v7(candidate_id):
        request.state.request_id = candidate_id
    try:
        payload = AiChatRequest.model_validate(raw)
    except ValidationError as exc:
        raise InvalidRequestError from exc
    # Issue #8 demo scope: deterministic mock only. A Gemini adapter is not implemented here.
    return deterministic_mock(payload)
