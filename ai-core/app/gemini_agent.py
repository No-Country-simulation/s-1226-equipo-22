from __future__ import annotations

import asyncio
import json
import os
import re
import unicodedata
from decimal import Decimal
from pathlib import Path
from typing import Any

from langdetect import DetectorFactory, LangDetectException, detect_langs
from pydantic import BaseModel, ConfigDict, Field, ValidationError

from app.main import (
    AGENT_CONFIDENCE_THRESHOLD,
    AgentIntent,
    AiChatRequest,
    AiChatResponse,
    AiOutputInvalidError,
    AiProviderUnavailableError,
    Confidence,
    ContextBlockType,
    EscalationReason,
)

PROMPT_PATH = Path(__file__).resolve().parent.parent / "prompts" / "agent.v1.md"
PROVIDER_TIMEOUT_SECONDS = 7
GEMINI_HTTP_TIMEOUT_MS = 10_000
TEMPERATURE = 0.1
DetectorFactory.seed = 0

# Fixed messages make the acceptance criteria verifiable without guessing at semantics.
NO_CONTEXT_ANSWER = "No tengo información suficiente para responder esta consulta sobre EcoShop."
OUT_OF_SCOPE_ANSWER = "Esta solicitud está fuera del alcance de EcoShop."
HUMAN_HANDOFF_ANSWER = "Has solicitado atención humana."


class ProviderConfidence(BaseModel):
    model_config = ConfigDict(extra="forbid")

    intent: float = Field(ge=0, le=1, allow_inf_nan=False)
    grounding: float = Field(ge=0, le=1, allow_inf_nan=False)


class ProviderOutput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    answer: str = Field(min_length=1, max_length=1200)
    intent: AgentIntent
    confidence: ProviderConfidence
    used_context_ids: list[str]
    escalation_reasons: list[EscalationReason]


# An inline schema keeps the provider schema independent of the HTTP contract.
PROVIDER_SCHEMA = {
    "type": "object",
    "properties": {
        "answer": {"type": "string"},
        "intent": {"type": "string", "enum": [item.value for item in AgentIntent]},
        "confidence": {
            "type": "object",
            "properties": {
                "intent": {"type": "number"},
                "grounding": {"type": "number"},
            },
            "required": ["intent", "grounding"],
        },
        "used_context_ids": {"type": "array", "items": {"type": "string"}},
        "escalation_reasons": {
            "type": "array",
            "items": {"type": "string", "enum": [item.value for item in EscalationReason]},
        },
    },
    "required": ["answer", "intent", "confidence", "used_context_ids", "escalation_reasons"],
}


async def generate_with_gemini(payload: AiChatRequest) -> str:
    from google import genai
    from google.genai import types

    key = os.getenv("GEMINI_API_KEY", "").strip()
    model = os.getenv("GEMINI_MODEL", "").strip()
    if not key or not model:
        raise AiProviderUnavailableError

    try:
        instructions = PROMPT_PATH.read_text(encoding="utf-8")
        options = types.HttpOptions(
            timeout=GEMINI_HTTP_TIMEOUT_MS,
            retry_options=types.HttpRetryOptions(attempts=1),
        )
        async with asyncio.timeout(PROVIDER_TIMEOUT_SECONDS):
            async with genai.Client(api_key=key, http_options=options).aio as client:
                result = await client.models.generate_content(
                    model=model,
                    contents=json.dumps(
                        payload.model_dump(mode="json", exclude={"request_id"}),
                        ensure_ascii=False,
                    ),
                    config=types.GenerateContentConfig(
                        system_instruction=instructions,
                        temperature=TEMPERATURE,
                        response_mime_type="application/json",
                        response_json_schema=PROVIDER_SCHEMA,
                    ),
                )
    except Exception:  # noqa: BLE001
        # Provider exceptions can contain request details. Do not expose or log them.
        raise AiProviderUnavailableError from None
    try:
        return result.text or ""
    except (AttributeError, ValueError):
        raise AiOutputInvalidError from None


_NUMBER_PATTERN = r"[-+]?\d+(?:[.,]\d+)*"
_NUMBER = re.compile(rf"(?<![\w.,])({_NUMBER_PATTERN})(?!\d|[.,]\d)")
_FOOTPRINT = re.compile(
    rf"(?<![\w.,])({_NUMBER_PATTERN})\s*(?:kg|kilogramos?)\s*(?:de\s+)?co2\s*e\b",
    re.IGNORECASE,
)
_FOOTPRINT_CLAIM = re.compile(
    rf"\bhuella(?:\s+(?:ambiental|estimada|total|de carbono))*\s*"
    rf"(?:(?:es|de|aproximadamente|:|=)\s*)+({_NUMBER_PATTERN})",
    re.IGNORECASE,
)
_SPELLED_NUMBER = re.compile(
    r"\b(?:cero|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|"
    r"trece|catorce|quince|diecis[eé]is|diecisiete|dieciocho|diecinueve|veinte|"
    r"veinti\w+|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|"
    r"cien|ciento|doscientos|trescientos|cuatrocientos|quinientos|seiscientos|"
    r"setecientos|ochocientos|novecientos|mil|mill[oó]n(?:es)?)\b",
    re.IGNORECASE,
)
_SPELLED_UNIT = re.compile(
    r"\b(?:un|una|uno)\s+(?:kg|kilogramos?)\s*(?:de\s+)?co2\s*e\b", re.IGNORECASE
)
_FOOTPRINT_CUE = re.compile(
    r"\b(?:huella|co2\s*e|carbono|emisiones|emite|emiten)\b", re.IGNORECASE
)

# Formatos de presentación que no pertenecen a una respuesta en texto plano.
_MARKUP = (
    re.compile(r"<(?:/?[A-Za-z][^<>]*|![^<>]*)>"),
    re.compile(r"`[^`\n]+`|~{3,}|`{3,}"),
    re.compile(r"\*{1,3}[^*\n]+\*{1,3}|~~[^~\n]+~~"),
    re.compile(r"(?<!\w)_{1,3}[^_\n]+_{1,3}(?!\w)"),
    re.compile(r"!?\[[^\]\n]+\]\s*(?:\([^\n]*\)|\[[^\]\n]*\])"),
    re.compile(r"(?m)^\s*(?:#{1,6}\s|>\s?|[-+*]\s+|\d+[.)]\s+)"),
    re.compile(r"(?m)^\s*(?:[-*_]\s*){3,}$|^\s*\|.+\|\s*$"),
)
_SHORT_SPANISH = frozenset({
    "sí", "no", "huella de carbono", "análisis de ciclo de vida",
    "dióxido de carbono equivalente", "impacto ambiental", "has solicitado atención humana",
})


def _normalized(text: str) -> str:
    return unicodedata.normalize("NFKC", text).replace("−", "-")


def _decimal(token: str) -> Decimal:
    # Mixed or repeated separators are ambiguous in Spanish and English.
    if token.count(",") + token.count(".") > 1:
        raise ValueError("Ambiguous number")
    return Decimal(token.replace(",", "."))


def _numbers_in_data(value: Any) -> set[Decimal]:
    if isinstance(value, bool) or value is None:
        return set()
    if isinstance(value, (str, int, float)):
        return {_decimal(n) for n in _NUMBER.findall(_normalized(str(value)))}
    if isinstance(value, dict):
        return set().union(*(_numbers_in_data(item) for item in value.values()))
    if isinstance(value, list):
        return set().union(*(_numbers_in_data(item) for item in value))
    return set()


def _footprints_in_data(value: Any) -> set[Decimal]:
    numbers: set[Decimal] = set()
    if isinstance(value, dict):
        for key, item in value.items():
            normalized_key = re.sub(r"[^a-z0-9]", "", str(key).lower())
            if (
                normalized_key.endswith("kgco2e")
                and isinstance(item, (str, int, float))
                and not isinstance(item, bool)
            ):
                token = _normalized(str(item)).strip()
                if re.fullmatch(_NUMBER_PATTERN, token):
                    numbers.add(_decimal(token))
            numbers.update(_footprints_in_data(item))
    elif isinstance(value, list):
        for item in value:
            numbers.update(_footprints_in_data(item))
    elif isinstance(value, str):
        numbers.update(_decimal(n) for n in _FOOTPRINT.findall(_normalized(value)))
    return numbers


def _validate_figures(answer: str, blocks: list[Any]) -> None:
    text = _normalized(answer)
    numbers: set[Decimal] = set()
    footprints: set[Decimal] = set()
    for block in blocks:
        source_text = _normalized(block.text)
        numbers.update(_decimal(n) for n in _NUMBER.findall(source_text))
        numbers.update(_numbers_in_data(block.data))
        footprints.update(_decimal(n) for n in _FOOTPRINT.findall(source_text))
        footprints.update(_footprints_in_data(block.data))

    # Every numeric literal must occur in cited evidence, even when the unit is omitted.
    answer_numbers = {_decimal(n) for n in _NUMBER.findall(text)}
    if not answer_numbers.issubset(numbers):
        raise ValueError("Unsupported number")
    # A volume, year or other number in a block cannot support a footprint claim.
    # Be conservative when a response mixes footprint and other quantities.
    if _FOOTPRINT_CUE.search(text) and not answer_numbers.issubset(footprints):
        raise ValueError("Unsupported footprint number")
    # A number elsewhere in the context cannot justify a footprint claim.
    claims = _FOOTPRINT.findall(text) + _FOOTPRINT_CLAIM.findall(text)
    if any(_decimal(n) not in footprints for n in claims):
        raise ValueError("Unsupported footprint")
    if _SPELLED_UNIT.search(text) or (
        _SPELLED_NUMBER.search(text)
        and _FOOTPRINT_CUE.search(text)
    ):
        raise ValueError("Spell out no quantities in footprint answers")


def _product_footprints(block: Any) -> set[Decimal]:
    def structured(value: Any) -> set[Decimal]:
        values: set[Decimal] = set()
        if isinstance(value, dict):
            for key, item in value.items():
                if re.sub(r"[^a-z0-9]", "", key.lower()) == "footprintkgco2e":
                    token = _normalized(str(item)).strip()
                    if not isinstance(item, bool) and re.fullmatch(_NUMBER_PATTERN, token):
                        values.add(_decimal(token))
                else:
                    values.update(structured(item))
        elif isinstance(value, list):
            for item in value:
                values.update(structured(item))
        return values

    return structured(block.data) or {
        _decimal(n) for n in _FOOTPRINT.findall(_normalized(block.text))
    }


def _validate_product_figures(answer: str, blocks: list[Any], available: list[Any]) -> None:
    products = [
        block for block in blocks
        if block.type in (ContextBlockType.PRODUCT_IMPACT, ContextBlockType.ALTERNATIVES)
    ]
    all_products = [
        block for block in available
        if block.type in (ContextBlockType.PRODUCT_IMPACT, ContextBlockType.ALTERNATIVES)
    ]
    # Una cifra por oración permite asociar el nombre con su propio bloque.
    for sentence in re.split(r"(?<=[.!?])\s+|[\n;]", _normalized(answer)):
        claims = _FOOTPRINT.findall(sentence) + _FOOTPRINT_CLAIM.findall(sentence)
        named = [
            block for block in all_products
            if re.search(rf"(?<!\w){re.escape(_normalized(block.title))}(?!\w)",
                         sentence, re.IGNORECASE)
        ]
        if not claims and _FOOTPRINT_CUE.search(sentence):
            claims = _NUMBER.findall(sentence)
        if not claims:
            continue
        if any(block.id not in {product.id for product in products} for block in named):
            raise ValueError("Product was not cited")
        if not products:
            continue
        if len(named) != 1:
            raise ValueError("Ambiguous product attribution")
        supported = _product_footprints(named[0])
        if any(_decimal(n) not in supported for n in claims):
            raise ValueError("Footprint does not match the named product")


def _validate_plain_text(answer: str) -> None:
    if any(pattern.search(answer) for pattern in _MARKUP):
        raise ValueError("Response must be plain text")


def _short_label(text: str) -> str:
    return " ".join(_normalized(text).casefold().strip(" .¡!¿?").split())


def _validate_spanish(answer: str, blocks: list[Any]) -> None:
    # Los nombres citados y términos españoles conocidos dan poco texto al detector.
    label = _short_label(answer)
    if label in _SHORT_SPANISH or any(
        len(block.title) <= 60 and len(block.title.split()) <= 6
        and label == _short_label(block.title)
        for block in blocks
    ):
        return
    # Ignore units and identifiers that can distort short language samples.
    text = re.sub(r"\b(?:kg|co2e)\b|\b\w*\d\w*\b", " ", answer, flags=re.IGNORECASE)
    try:
        languages = detect_langs(text)
    except LangDetectException:
        raise ValueError("Unable to identify response language") from None
    if not languages or languages[0].lang != "es" or languages[0].prob < 0.75:
        raise ValueError("Response must be in Spanish")


def validate_provider_output(raw: str, payload: AiChatRequest) -> AiChatResponse:
    try:
        output = ProviderOutput.model_validate_json(raw)
        blocks = {block.id: block for block in payload.context_blocks}
        ids = output.used_context_ids
        if len(ids) != len(set(ids)) or any(item not in blocks for item in ids):
            raise ValueError("Invalid context references")
        cited_blocks = [blocks[item] for item in ids]
        _validate_plain_text(output.answer)
        _validate_spanish(output.answer, cited_blocks)
        _validate_figures(output.answer, cited_blocks)
        _validate_product_figures(output.answer, cited_blocks, payload.context_blocks)
        if re.search(r"\b[a-z0-9-]+\.[a-z]{2,}\b", output.answer, re.IGNORECASE):
            raise ValueError("Links are not permitted")
        if output.intent == AgentIntent.OUT_OF_SCOPE and (
            EscalationReason.OUT_OF_SCOPE not in output.escalation_reasons
        ):
            raise ValueError("Missing out of scope reason")
        if output.intent != AgentIntent.OUT_OF_SCOPE and (
            EscalationReason.OUT_OF_SCOPE in output.escalation_reasons
        ):
            raise ValueError("Unexpected out of scope reason")
        if (ids or output.intent in (AgentIntent.OUT_OF_SCOPE, AgentIntent.HUMAN_HANDOFF)) and (
            EscalationReason.NO_CONTEXT_FOUND in output.escalation_reasons
        ):
            raise ValueError("Unexpected missing context reason")
        if not ids and output.intent not in (AgentIntent.OUT_OF_SCOPE, AgentIntent.HUMAN_HANDOFF) and (
            EscalationReason.NO_CONTEXT_FOUND not in output.escalation_reasons
        ):
            raise ValueError("Missing context reason")
        if output.intent == AgentIntent.OUT_OF_SCOPE:
            if output.answer.strip() != OUT_OF_SCOPE_ANSWER:
                raise ValueError("Missing out of scope message")
        elif output.intent == AgentIntent.HUMAN_HANDOFF:
            if output.answer.strip() != HUMAN_HANDOFF_ANSWER:
                raise ValueError("Missing human request acknowledgement")
        elif not ids and output.answer.strip() != NO_CONTEXT_ANSWER:
            raise ValueError("Missing insufficient context message")
        confidence = min(output.confidence.intent, output.confidence.grounding)
        reasons = [reason for reason in dict.fromkeys(output.escalation_reasons)
                   if reason != EscalationReason.LOW_CONFIDENCE]
        if confidence < AGENT_CONFIDENCE_THRESHOLD and EscalationReason.LOW_CONFIDENCE not in reasons:
            reasons.append(EscalationReason.LOW_CONFIDENCE)
        return AiChatResponse(
            request_id=payload.request_id,
            answer=output.answer,
            intent=output.intent,
            confidence=Confidence(
                intent=output.confidence.intent,
                grounding=output.confidence.grounding,
                **{"global": confidence},
            ),
            used_context_ids=ids,
            escalation_reasons=reasons,
        )
    except (ValidationError, ValueError, ArithmeticError):
        raise AiOutputInvalidError from None


async def grounded_chat(payload: AiChatRequest) -> AiChatResponse:
    raw = await generate_with_gemini(payload)
    return validate_provider_output(raw, payload)

