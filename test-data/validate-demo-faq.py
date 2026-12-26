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


def normalize_markdown(text: str) -> str:
    """Remove presentation markers used in the notice blockquotes."""
    return " ".join(text.replace("**", "").replace("`", "").split())


def validate_documentation(data: dict, doc_text: str, errors: list[str]) -> None:
    for key, section in (("banner", "2.1"), ("footer", "2.2"), ("chat_privacy", "2.3")):
        match = re.search(
            rf"^### {re.escape(section)} .*?\n(.*?)(?=^### |^---|\Z)",
            doc_text, re.MULTILINE | re.DOTALL,
        )
        quotes = re.findall(r"^> ?(.*)$", match[1], re.MULTILINE) if match else []
        value = data.get("prototype_notice", {}).get(key)
        if not isinstance(value, str) or not quotes or normalize_markdown(" ".join(quotes)) != normalize_markdown(value):
            errors.append(f"prototype_notice.{key}: no coincide con Markdown")

    sources = data.get("sources", [])
    catalog = {source["id"]: source for source in sources}
    if len(catalog) != len(sources):
        errors.append("IDs duplicados en el catálogo de fuentes")
    section = re.search(r"^## 4\. .*?\n(.*?)(?=^## |\Z)", doc_text, re.MULTILINE | re.DOTALL)
    table_rows = []
    if section:
        for line in section[1].splitlines():
            if line.startswith("|"):
                cells = [cell.strip() for cell in line.strip("|").split("|")]
                if len(cells) == 4 and re.fullmatch(r"`[a-z0-9_]+`", cells[0]):
                    table_rows.append((cells[0].strip("`"), cells[1], cells[2], cells[3]))
    if len(table_rows) != len(catalog) or {row[0] for row in table_rows} != set(catalog):
        errors.append("La tabla Markdown y el catálogo de fuentes deben tener los mismos IDs únicos")
    for source_id, name, target, license_name in table_rows:
        source = catalog.get(source_id)
        if not source:
            continue
        if name != source.get("name") or license_name != source.get("license"):
            errors.append(f"{source_id}: nombre o licencia distintos en Markdown")
        location = source.get("path") or source.get("url")
        documented = re.findall(r"`([^`]+)`", target)
        if target.startswith(("https://", "http://")):
            documented.append(target)
        if location not in documented:
            errors.append(f"{source_id}: ruta o URL distinta en Markdown")
        if source.get("path") and not (ROOT / source["path"]).is_file():
            errors.append(f"{source_id}: archivo de fuente inexistente")

    blocks = re.findall(r"^#### \d+\. `([^`]+)`\n(.*?)(?=^#### |^### |^---|\Z)", doc_text, re.MULTILINE | re.DOTALL)
    entries = {entry["id"]: entry for entry in data.get("faq_entries", [])}
    if len(blocks) != len(entries) or {faq_id for faq_id, _ in blocks} != set(entries):
        errors.append("Las secciones FAQ de Markdown no coinciden con el JSON")
    used_sources = set()
    for faq_id, block in blocks:
        entry = entries.get(faq_id)
        if not entry:
            continue
        for label, field in (("Pregunta", "question"), ("Respuesta", "answer")):
            match = re.search(rf"^- \*\*{label}:\*\* (.*)$", block, re.MULTILINE)
            if not match or match[1] != entry[field]:
                errors.append(f"{faq_id}: {label} no coincide con Markdown")
        match = re.search(r"^- \*\*IDs de fuente:\*\* (.*)$", block, re.MULTILINE)
        documented_ids = re.findall(r"`([^`]+)`", match[1]) if match else []
        source_ids = entry.get("source_ids", [])
        if documented_ids != source_ids or len(set(source_ids)) != len(source_ids):
            errors.append(f"{faq_id}: IDs de fuente distintos o duplicados en Markdown")
        used_sources.update(source_ids)
        backing = re.search(r"^- \*\*Respaldo:\*\* (.*)$", block, re.MULTILINE)
        if backing:
            for path in re.findall(r"`([^`]+\.md)`", backing[1]):
                if not any(catalog.get(sid, {}).get("path") == path for sid in source_ids):
                    errors.append(f"{faq_id}: {path} no está vinculado en source_ids")
    if used_sources != set(catalog):
        errors.append("El catálogo debe coincidir con las fuentes utilizadas por las FAQ")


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

    validate_documentation(data, doc_text, errors)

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