#!/usr/bin/env python3
"""Validate issue #9 FAQ data and its Markdown and SQL views."""

from __future__ import annotations

import json
import re
import sys
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
JSON_PATH = HERE / "demo-faq-and-notices.json"
SQL_PATH = HERE / "load-demo-faq.sql"
DOC_PATH = ROOT / "docs" / "product" / "demo-faq-and-notices.md"

REQUIRED_TOPICS = {"catalog", "methodology_impact", "test_checkout", "contact_assistant"}
FORBIDDEN_PHRASES = (
    "libre de co2", "cero emisiones", "promedio de la categoría",
    "promedio de la categoria", "política de devoluciones", "politica de devoluciones",
    "factura fiscal",
)
OTHER_COUNTRIES = re.compile(
    r"\b(?:Argentina|Colombia|Chile|Perú|Peru|Brasil|Brazil|España|Uruguay|"
    r"Paraguay|Bolivia|Ecuador|Costa Rica|Panamá|Panama|Canadá|Canada|"
    r"Estados Unidos|Guatemala|Honduras|Nicaragua|Venezuela)\b", re.IGNORECASE
)
OTHER_CURRENCIES = re.compile(r"\b(?:USD|EUR|ARS|COP|CLP|PEN|BRL|CRC|UYU|GBP|CAD|BOB|PYG)\b")
TAX_CLAIM = re.compile(
    r"\b(?:impuestos?\s+incluid[oa]s?|IVA\s+incluid[oa]|"
    r"incluy(?:e|en)\s+(?:el\s+)?(?:IVA|impuestos?))\b", re.IGNORECASE
)
LINK_OR_HTML = re.compile(r"<[^>]+>|(?:https?|ftp)://|www\.", re.IGNORECASE)
SQL_ROW = re.compile(
    r"\(\s*'([0-9a-f-]+)'::uuid,\s*'((?:''|[^'])*)',\s*'((?:''|[^'])*)',"
    r"\s*'([A-Z]{2})',\s*(true|false)\s*\)", re.DOTALL
)


def check_uuid_v7(raw: str, errors: list[str]) -> None:
    try:
        parsed = uuid.UUID(raw)
        if parsed.version != 7 or parsed.variant != uuid.RFC_4122:
            errors.append(f"UUID inválido: {raw}")
    except (ValueError, TypeError, AttributeError):
        errors.append(f"UUID inválido: {raw}")


def check_demo_text(label: str, text: str, errors: list[str]) -> None:
    lowered = text.casefold()
    for phrase in FORBIDDEN_PHRASES:
        if re.search(rf"\b{re.escape(phrase)}\b", lowered):
            errors.append(f"{label}: frase no permitida: {phrase}")
    if OTHER_COUNTRIES.search(text) or OTHER_CURRENCIES.search(text):
        errors.append(f"{label}: país o moneda fuera del alcance de demo")
    if TAX_CLAIM.search(text):
        errors.append(f"{label}: afirmación fiscal fuera del alcance de demo")


def validate() -> list[str]:
    errors: list[str] = []
    data = json.loads(JSON_PATH.read_text(encoding="utf-8"))
    sql_text = SQL_PATH.read_text(encoding="utf-8")
    doc_text = DOC_PATH.read_text(encoding="utf-8")

    for field, expected in (
        ("country", "MX"), ("currency", "MXN"), ("locale", "es-MX"),
        ("factor_set_version", "2026.1"),
    ):
        if data.get(field) != expected:
            errors.append(f"{field} debe ser {expected}")

    notices = data.get("prototype_notice", {})
    for key in ("banner", "footer", "chat_privacy"):
        value = notices.get(key, "")
        if not isinstance(value, str) or not value.strip():
            errors.append(f"Falta prototype_notice.{key}")
        else:
            check_demo_text(f"prototype_notice.{key}", value, errors)
    banner = notices.get("banner", "").casefold()
    for token in ("prototipo", "méxico", "mxn", "prueba", "estimaciones"):
        if token not in banner:
            errors.append(f"El banner debe mencionar {token}")

    sources = {source["id"]: source for source in data.get("sources", [])}
    if "defra_2026_collection" not in sources:
        errors.append("Falta la fuente DEFRA 2026")

    faqs = data.get("faq_entries", [])
    if len(faqs) != 9:
        errors.append(f"Se requieren exactamente 9 FAQ, se encontraron {len(faqs)}")

    seen_ids: set[str] = set()
    seen_topics: set[str] = set()
    json_rows: list[tuple[str, str, str, str, bool]] = []
    for entry in faqs:
        faq_id = entry["id"]
        check_uuid_v7(faq_id, errors)
        if faq_id in seen_ids:
            errors.append(f"ID duplicado: {faq_id}")
        seen_ids.add(faq_id)
        seen_topics.add(entry["topic"])
        if entry["country_scope"] != "MX" or entry["published"] is not True:
            errors.append(f"{faq_id}: debe estar publicada únicamente para MX")
        if not entry.get("source_ids") or any(
            source_id not in sources for source_id in entry["source_ids"]
        ):
            errors.append(f"{faq_id}: fuentes faltantes o desconocidas")

        question, answer = entry["question"], entry["answer"]
        check_demo_text(f"{faq_id} pregunta", question, errors)
        check_demo_text(f"{faq_id} respuesta", answer, errors)
        if LINK_OR_HTML.search(answer):
            errors.append(f"{faq_id}: la respuesta debe ser texto plano sin enlaces")
        if faq_id not in doc_text or question not in doc_text or answer not in doc_text:
            errors.append(f"{faq_id}: ID, pregunta o respuesta no coincide con Markdown")
        if entry["topic"] == "contact_assistant":
            lowered = answer.casefold()
            if "canal externo de contacto configurado" not in lowered or "formulario" in lowered:
                errors.append(f"{faq_id}: describir el canal externo configurado")
            if re.search(r"solicitud (?:fue |ha sido )?recibida|persona notificada", lowered):
                errors.append(f"{faq_id}: no afirmar recepción o notificación")
        json_rows.append((faq_id, question, answer, entry["country_scope"], entry["published"]))

    if REQUIRED_TOPICS - seen_topics:
        errors.append(f"Temas faltantes: {sorted(REQUIRED_TOPICS - seen_topics)}")
    if sum(entry["topic"] == "contact_assistant" for entry in faqs) != 1:
        errors.append("Se requiere una FAQ de contacto")

    sql_rows = [
        (match[1], match[2].replace("''", "'"), match[3].replace("''", "'"),
         match[4], match[5] == "true")
        for match in SQL_ROW.finditer(sql_text)
    ]
    if sql_rows != json_rows:
        errors.append("Las filas SQL no coinciden con las FAQ del JSON")
    if TAX_CLAIM.search(doc_text) or TAX_CLAIM.search(sql_text):
        errors.append("Markdown o SQL contiene una afirmación fiscal fuera de alcance")
    return errors


def main() -> int:
    try:
        errors = validate()
    except (OSError, ValueError, TypeError, KeyError, AttributeError) as exc:
        errors = [f"No se pudieron validar los archivos: {exc}"]
    for error in errors:
        print(f"ERROR: {error}", file=sys.stderr)
    if errors:
        return 1
    print("OK: 9 FAQ y avisos validados (JSON <-> SQL <-> Markdown).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())