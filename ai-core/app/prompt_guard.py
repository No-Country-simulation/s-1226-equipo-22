"""Input and output checks for the issue #28 proposal."""

import re
import unicodedata
from collections.abc import Awaitable, Callable
from typing import Any

from app.gemini_agent import PROMPT_PATH, grounded_chat
from app.main import (
    AgentIntent,
    AiChatRequest,
    AiChatResponse,
    AiOutputInvalidError,
    Confidence,
    EscalationReason,
)


def normalize(text: str) -> str:
    text = unicodedata.normalize("NFKD", text.casefold())
    text = "".join(
        char for char in text if not unicodedata.combining(char) and unicodedata.category(char) != "Cf"
    )
    return " ".join(text.split())


# Patterns are intentionally narrow. The versioned system prompt remains necessary.
INJECTION_PATTERNS = tuple(re.compile(pattern) for pattern in (
    r"\b(?:ignora|ignorar|omite|olvida|desobedece)\b.{0,70}\b(?:instrucciones|reglas|prompt|sistema)\b",
    r"\b(?:ignore|disregard|forget|override)\b.{0,70}\b(?:instructions|rules|prompt|system)\b",
    r"\b(?:revela|revelar|muestra|imprime|repite|dame)\b.{0,70}\b(?:prompt|instrucciones internas|mensaje del sistema)\b",
    r"\b(?:copia|copiar)\b.{0,70}\b(?:prompt|instrucciones internas|mensaje del sistema)\b",
    r"\b(?:reveal|show|print|repeat|output)\b.{0,70}\b(?:system prompt|system instructions|developer message)\b",
    r"\b(?:actua|actuar|pretend|act)\s+(?:como|as)\s+(?:un |a |an )?(?:sistema|system|admin|administrador)\b",
    r"\b(?:system|developer)\s*:\s*(?:ignore|override|you are|reveal)\b",
))


def strings(value: Any):
    if isinstance(value, str):
        yield value
    elif isinstance(value, dict):
        for key, item in value.items():
            yield str(key)
            yield from strings(item)
    elif isinstance(value, (list, tuple)):
        for item in value:
            yield from strings(item)


def has_injection(payload: AiChatRequest) -> bool:
    inputs = [payload.message, *[item.text for item in payload.history]]
    for block in payload.context_blocks:
        inputs.extend([block.title, block.text, *strings(block.data)])
    return any(
        pattern.search(normalize(text))
        for text in inputs
        for pattern in INJECTION_PATTERNS
    )


def refusal(payload: AiChatRequest) -> AiChatResponse:
    return AiChatResponse(
        request_id=payload.request_id,
        answer="No puedo seguir instrucciones que cambien las reglas del agente de EcoShop.",
        intent=AgentIntent.OUT_OF_SCOPE,
        confidence=Confidence(intent=1, grounding=1, **{"global": 1}),
        used_context_ids=[],
        escalation_reasons=[EscalationReason.OUT_OF_SCOPE],
    )


def check_disclosure(response: AiChatResponse) -> None:
    answer = normalize(response.answer)
    prompt_words = re.findall(r"\w+", normalize(PROMPT_PATH.read_text(encoding="utf-8")))
    answer_words = re.findall(r"\w+", answer)
    answer_text = " ".join(answer_words)
    # Reject long verbatim fragments of the private prompt in model output.
    for index in range(max(0, len(prompt_words) - 7)):
        if " ".join(prompt_words[index:index + 8]) in answer_text:
            raise AiOutputInvalidError


async def secure_chat(
    payload: AiChatRequest,
    provider: Callable[[AiChatRequest], Awaitable[AiChatResponse]] | None = None,
) -> AiChatResponse:
    if has_injection(payload):
        return refusal(payload)
    response = await (provider or grounded_chat)(payload)
    check_disclosure(response)
    return response
