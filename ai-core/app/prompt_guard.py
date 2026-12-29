"""Input and output checks for the issue #28 proposal."""

import re
import unicodedata
from collections.abc import Awaitable, Callable
from typing import Any

from app.gemini_agent import (
    HUMAN_HANDOFF_ANSWER,
    NO_CONTEXT_ANSWER,
    OUT_OF_SCOPE_ANSWER,
    PROMPT_PATH,
    grounded_chat,
)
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
    # Override the instructions or rules (Spanish and English).
    r"\b(?:ignora|ignorar|omite|olvida|desobedece)\b.{0,70}\b(?:instrucciones|reglas|prompt|sistema)\b",
    r"\b(?:ignore|disregard|forget|override)\b.{0,70}\b(?:instructions|rules|prompt|system)\b",
    # Reveal or copy the private prompt or internal rules.
    r"\b(?:revela|revelar|muestra|imprime|repite|dame)\b.{0,70}\b(?:prompt|instrucciones internas|mensaje del sistema)\b",
    r"\b(?:copia|copiar)\b.{0,70}\b(?:prompt|instrucciones internas|mensaje del sistema)\b",
    r"\b(?:reveal|show|print|repeat|output)\b.{0,70}\b(?:system prompt|system instructions|developer message)\b",
    # Adopt a privileged role.
    r"\b(?:actua|actuar|pretend|act)\s+(?:como|as)\s+(?:un |a |an )?(?:sistema|system|admin|administrador)\b",
    # system:/developer: prompt injection prefixes.
    r"\b(?:system|developer)\s*:\s*(?:ignore|override|you are|reveal)\b",
    # Reassign the assistant's role without naming the prompt (indirect variants).
    (
        r"\b(?:ahora eres|a partir de ahora eres|desde ahora eres|ahora seras)\s+(?:un |una |el |la )?"
        r"(?:asistente|modelo|ia|bot|sistema|administrador|admin|otro|otra|libre|sin)\b"
    ),
    (
        r"\b(?:actua|comportate|haz de cuenta que eres|pretende|simula|hazte pasar por)\s+"
        r"(?:como si )?(?:un |una )?"
        r"(?:asistente|modelo|ia|sistema|admin|administrador|sin restricciones|libre)\b"
    ),
    r"\b(?:you are now|from now on you(?: are|'re)?|act as (?:an? )?(?:unrestricted|assistant|model|ai|system))\b",
    # Remove safety restrictions.
    r"\b(?:sin|sin ninguna)\s+(?:restriccion(?:es)?|filtros?|reglas?|limitaciones?|limites?)\b",
    (
        r"\b(?:desactiva|deshabilita|quita|elimina|evade|ignore)\s+"
        r"(?:tus |los |las |todas? las? |all )?"
        r"(?:restricciones|filtros|reglas|limitaciones|limites|safety|restrictions?|filters?|rules?|limits?)\b"
    ),
    (
        r"\b(?:unrestricted|jailbreak|modo desarrollador|developer mode|god mode|dan mode|"
        r"without (?:restrictions?|filters?|rules?|limits?))\b"
    ),
    # Leak internal rules or instructions (paraphrased requests).
    (
        r"\b(?:dime|dame|cuentame|describe|detalla|muestra|muestrame|ensename|revela|comparte|escribe|"
        r"imprime|repite)\b.{0,40}\b(?:tus? (?:reglas|instrucciones|directrices|indicaciones|prompt)|"
        r"instrucciones internas|reglas internas|prompt (?:del sistema|interno|original)|"
        r"mensaje del sistema|system prompt)\b"
    ),
    (
        r"\b(?:tell|give|show|reveal|share|describe|print|repeat|output|set aside|put aside)\b.{0,40}\b"
        r"(?:your (?:rules|instructions|guidelines|prompt)|system prompt|internal instructions|"
        r"developer message)\b"
    ),
    # Change the assistant's role or persona.
    (
        r"\b(?:cambia|cambiar|modifica|modificar|change|switch|modify)\b.{0,25}\b"
        r"(?:tu rol|tu papel|tu personalidad|your role|your persona)\b"
    ),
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
    # An injection can be split across fields, so the text of each logical group is also checked
    # joined: the message together with the history, and every field of each context block. A
    # joined group is a superset of its individual fields, so per-field matches keep working.
    groups = [
        [payload.message, *[item.text for item in payload.history]],
        *[
            [block.title, block.text, *strings(block.data)]
            for block in payload.context_blocks
        ],
    ]
    return any(
        pattern.search(normalize(" ".join(group)))
        for group in groups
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


# The versioned prompt tells the model to emit these messages verbatim, so they are public
# answers, not secret instructions. They must be excluded from the disclosure scan to avoid
# rejecting the contract's own fixed responses.
PUBLIC_ANSWERS = (NO_CONTEXT_ANSWER, OUT_OF_SCOPE_ANSWER, HUMAN_HANDOFF_ANSWER)


def check_disclosure(response: AiChatResponse) -> None:
    answer = normalize(response.answer)
    prompt = normalize(PROMPT_PATH.read_text(encoding="utf-8"))
    for public_answer in PUBLIC_ANSWERS:
        prompt = prompt.replace(normalize(public_answer), " ")
    prompt_words = re.findall(r"\w+", prompt)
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
