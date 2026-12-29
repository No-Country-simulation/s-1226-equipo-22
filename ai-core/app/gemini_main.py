"""Operational entry point: the issue #17 Gemini agent with the issue #28 guard."""

import json

from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from pydantic import ValidationError

from app import main as contract
from app.prompt_guard import secure_chat

app = FastAPI(title="EcoShop AI Core", version="0.4.0")
app.middleware("http")(contract.add_request_id_header)
app.add_exception_handler(contract.InvalidRequestError, contract.request_validation_error_handler)
app.add_exception_handler(RequestValidationError, contract.request_validation_error_handler)
app.add_exception_handler(HTTPException, contract.http_error_handler)
app.add_exception_handler(Exception, contract.unexpected_error_handler)
app.add_exception_handler(contract.AiOutputInvalidError, contract.ai_output_invalid_handler)
app.add_exception_handler(
    contract.AiProviderUnavailableError, contract.ai_provider_unavailable_handler
)
app.get("/health/live")(contract.health_live)


@app.post(
    "/api/v1/ai/chat",
    response_model=contract.AiChatResponse,
    dependencies=[Depends(contract.require_internal_key)],
)
async def ai_chat(request: Request) -> contract.AiChatResponse:
    body = await contract.read_limited_body(request)
    try:
        raw = json.loads(body)
    except (ValueError, RecursionError):
        raise contract.InvalidRequestError from None
    candidate_id = raw.get("request_id") if isinstance(raw, dict) else None
    if contract._is_uuid_v7(candidate_id):
        request.state.request_id = candidate_id
    try:
        payload = contract.AiChatRequest.model_validate(raw)
    except ValidationError:
        raise contract.InvalidRequestError from None
    return await secure_chat(payload)
